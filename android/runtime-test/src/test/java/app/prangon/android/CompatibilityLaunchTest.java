package app.prangon.android;
import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import android.content.res.Resources;
import android.util.TypedValue;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
/** Representative lower-API real framework cold launch/resume (no live data). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,26,30})
public class CompatibilityLaunchTest {
 @Test public void legacyStartingThemeAndColdLaunch()throws Exception{
  StartupTest.session(null);
  var c=Robolectric.buildActivity(NativeActivity.class).setup();
  NativeActivity a=c.get();
  assertTrue(StartupTest.hasText(StartupTest.root(a),"Welcome back"));assertFalse(a.isFinishing());
  ActivityInfo info=a.getPackageManager().getActivityInfo(new ComponentName(a,NativeActivity.class),0);
  Resources.Theme t=a.getResources().newTheme();t.applyStyle(info.theme,true);TypedValue value=new TypedValue();
  assertTrue(t.resolveAttribute(android.R.attr.windowBackground,value,true));assertTrue(value.resourceId!=0);
  c.pause().resume();assertTrue(StartupTest.hasText(StartupTest.root(a),"Sign in"));c.pause().stop().destroy();StartupTest.session(null);
 }
}
