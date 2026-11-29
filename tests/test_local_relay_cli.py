import concurrent.futures
import json
import socket
import subprocess
import sys
import unittest
from pathlib import Path
from urllib.request import Request, urlopen

from test_room_relay import handshake


class LocalRelayCliTest(unittest.TestCase):
    def test_relay_option_advertises_and_pairs_the_bound_endpoint(self):
        script = Path(__file__).resolve().parents[1] / 'tools' / 'account_service.py'
        with subprocess.Popen(
            [sys.executable, str(script), '--database', ':memory:', '--port', '0', '--relay-port', '0'],
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
        ) as process:
            with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
                try:
                    startup = executor.submit(process.stdout.readline).result(timeout=10)
                    self.assertRegex(startup, r"^Local service on \('127\.0\.0\.1', \d+\)")
                    port = int(startup.rsplit(',', 1)[1].strip().rstrip(')'))

                    def request(operation, data, token=''):
                        headers = {'Content-Type': 'application/json', 'Authorization': f'Bearer {token}'}
                        url = f'http://127.0.0.1:{port}/v1/{operation}'
                        with urlopen(Request(url, json.dumps(data).encode(), headers), timeout=5) as reply:
                            return json.load(reply)

                    host = request('register', {'name': 'RelayHost', 'password': 'test password host'})['token']
                    guest = request('register', {'name': 'RelayGuest', 'password': 'test password guest'})['token']
                    self.assertTrue(request('list-rooms', {}, guest)['relay'])
                    room = request('publish-room', {
                        'name': 'Local relay test', 'port': 12345, 'profile': 'lf2-classic',
                        'capacity': 2, 'relay': True,
                    }, host)['id']
                    host_ticket = request('relay-ticket', {'room': room, 'role': 'host'}, host)
                    guest_ticket = request('relay-ticket', {'room': room, 'role': 'join'}, guest)
                    relay = host_ticket['relay']
                    self.assertEqual(relay, guest_ticket['relay'])
                    self.assertEqual(relay['host'], '127.0.0.1')
                    address = relay['host'], relay['port']
                    with socket.create_connection(address, timeout=5) as host_socket:
                        with socket.create_connection(address, timeout=5) as guest_socket:
                            host_pair = executor.submit(handshake, host_socket, {'ticket': host_ticket['ticket']})
                            handshake(guest_socket, {'ticket': guest_ticket['ticket']})
                            host_pair.result(timeout=5)
                            guest_socket.sendall(b'x')
                            self.assertEqual(host_socket.recv(1), b'x')
                finally:
                    if process.poll() is None:
                        process.terminate()
                    process.wait(timeout=5)
