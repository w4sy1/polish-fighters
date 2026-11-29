package io.github.openlf2.openlf2;

import static org.junit.Assert.*;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w800dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StartScreenTest {
 private void render(View view,String name) throws Exception {
  view.measure(View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY));
  view.layout(0,0,800,360);
  assertTrue(view.findViewById(R.id.pf_status).getWidth()>0);
  String directory=System.getenv("PF_SCREENSHOTS");
  if(directory!=null){File folder=new File(directory);assertTrue(folder.isDirectory()||folder.mkdirs());Bitmap bitmap=Bitmap.createBitmap(800,360,Bitmap.Config.ARGB_8888);view.draw(new Canvas(bitmap));try(FileOutputStream output=new FileOutputStream(new File(folder,name+".png"))){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();}
 }
 @Test public void androidToolsReturnToGameWithoutRequestingBattleMenu() throws Exception {
  try(ActivityController<BluetoothLobbyActivity> controller=Robolectric.buildActivity(BluetoothLobbyActivity.class).setup()){
   BluetoothLobbyActivity activity=controller.get();
   render(activity.findViewById(R.id.pf_screen),"android-tools");
   assertEquals(View.GONE,activity.findViewById(R.id.pf_cancel).getVisibility());
   activity.findViewById(R.id.pf_quit).performClick();
   assertFalse(new MobileCodeSettings(activity.getFilesDir()).read().has("little_fighters_start_menu"));
   Intent next=Shadows.shadowOf(activity).getNextStartedActivity();
   assertEquals(OpenLF2Activity.class.getName(),next.getComponent().getClassName());
  }
 }
 @Test public void androidToolsOpenTheSameGameMenuForConnections() throws Exception {
  try(ActivityController<BluetoothLobbyActivity> controller=Robolectric.buildActivity(BluetoothLobbyActivity.class).setup()){
   BluetoothLobbyActivity activity=controller.get();
   activity.findViewById(R.id.pf_network).performClick();
   Intent next=Shadows.shadowOf(activity).getNextStartedActivity();
   assertEquals(OpenLF2Activity.class.getName(),next.getComponent().getClassName());
   assertEquals("remote",new MobileCodeSettings(activity.getFilesDir()).read()
       .optString("little_fighters_start_menu"));
  }
 }
 @Test public void loadingAndErrorUseNewLayout() throws Exception {
  android.content.Context context=new ContextThemeWrapper(RuntimeEnvironment.getApplication(),R.style.Theme_PolishFighters);
  View root=LayoutInflater.from(context).inflate(R.layout.activity_game_bootstrap,null);
  render(root,"loading");
  ((TextView)root.findViewById(R.id.pf_loading_title)).setText(R.string.pf_error_title);
  ((TextView)root.findViewById(R.id.pf_status)).setText("Przykładowy komunikat błędu");
  ((TextView)root.findViewById(R.id.pf_loading_note)).setText(R.string.pf_error_help);
  root.findViewById(R.id.pf_progress).setVisibility(View.GONE);root.findViewById(R.id.pf_loading_percent).setVisibility(View.GONE);
  root.findViewById(R.id.pf_retry).setVisibility(View.VISIBLE);root.findViewById(R.id.pf_updates).setVisibility(View.VISIBLE);
  render(root,"error");assertTrue(root.findViewById(R.id.pf_retry).getHeight()>=56);
 }
}
