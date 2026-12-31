package app.prangon.android;
import android.content.Context;import android.content.res.Configuration;import android.content.res.Resources;import android.graphics.drawable.*;import android.util.TypedValue;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class NativeSplashResourceTest {
 static int id(Context c,String name,String type){int id=c.getResources().getIdentifier(name,type,c.getPackageName());assertNotEquals(0,id);return id;}
 static int themeRef(Resources.Theme t,int attr){TypedValue v=new TypedValue();assertTrue(t.resolveAttribute(attr,v,true));assertNotEquals(0,v.resourceId);return v.resourceId;}
 static int dp(Context c,int value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
 @Test public void nativeStartingThemeUsesOriginalMarkAndBrandingInDayNight()throws Exception{
  Context app=RuntimeEnvironment.getApplication();
  for(int night:new int[]{Configuration.UI_MODE_NIGHT_NO,Configuration.UI_MODE_NIGHT_YES}){
   Configuration config=new Configuration(app.getResources().getConfiguration());config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|night;Context c=app.createConfigurationContext(config);
   Resources.Theme theme=c.getResources().newTheme();theme.applyStyle(id(c,"PrangonStartingTheme","style"),true);
   int mark=id(c,"prangon_splash_mark","drawable"),branding=id(c,"prangon_splash_branding","drawable"),bg=id(c,"prangon_splash_bg","color");
   assertEquals(mark,themeRef(theme,android.R.attr.windowSplashScreenAnimatedIcon));assertEquals(branding,themeRef(theme,android.R.attr.windowSplashScreenBrandingImage));
   TypedValue v=new TypedValue();assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenBackground,v,true));assertEquals(c.getResources().getColor(bg,theme),v.data);
   BitmapDrawable bitmap=(BitmapDrawable)c.getResources().getDrawable(mark,theme);assertEquals(512,bitmap.getBitmap().getWidth());assertEquals(512,bitmap.getBitmap().getHeight());
   LayerDrawable slot=(LayerDrawable)c.getResources().getDrawable(branding,theme);assertEquals(dp(c,200),slot.getLayerWidth(0));assertEquals(dp(c,80),slot.getLayerHeight(0));assertEquals(dp(c,200),slot.getLayerWidth(1));assertEquals(dp(c,61),slot.getLayerHeight(1));
   BitmapDrawable word=(BitmapDrawable)slot.getDrawable(1);assertEquals(508,word.getBitmap().getWidth());assertEquals(155,word.getBitmap().getHeight());
  }
 }
 @Test public void legacySplashWordmarkHasOriginalAspectRatioAndManifestStartingTheme()throws Exception{
  Context c=RuntimeEnvironment.getApplication();LayerDrawable legacy=(LayerDrawable)c.getResources().getDrawable(id(c,"prangon_splash_legacy","drawable"),c.getTheme());assertEquals(2,legacy.getNumberOfLayers());assertEquals(dp(c,224),legacy.getLayerWidth(1));assertEquals(dp(c,68),legacy.getLayerHeight(1));BitmapDrawable word=(BitmapDrawable)legacy.getDrawable(1);assertEquals(508,word.getBitmap().getWidth());assertEquals(155,word.getBitmap().getHeight());
  android.content.pm.ActivityInfo info=c.getPackageManager().getActivityInfo(new android.content.ComponentName(c,NativeActivity.class),0);assertEquals(id(c,"PrangonStartingTheme","style"),info.theme);
 }
}
