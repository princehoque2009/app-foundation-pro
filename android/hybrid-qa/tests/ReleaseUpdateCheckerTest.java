package app.prangon.android;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class ReleaseUpdateCheckerTest {
    final long NOW=1730000000000L;
    JSONObject manifest()throws Exception{return new JSONObject().put("enabled",true).put("versionCode",17).put("versionName","1.3.1").put("downloadPath","/downloads/prangon-1.3.1.apk").put("sizeBytes",12000000).put("sha256","a".repeat(64)).put("releaseNotes",new JSONArray().put("Fixed scrolling"));}
    SharedPreferences prefs(){SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("updates-fixture",Context.MODE_PRIVATE);p.edit().clear().commit();return p;}
    void rejects(JSONObject obj)throws Exception{try{ReleaseUpdateChecker.parse(obj.toString(),16);fail("accepted malformed metadata");}catch(IllegalArgumentException expected){}}
    @Test public void newerInstalledAndDisabled()throws Exception{
        ReleaseUpdateChecker.Release r=ReleaseUpdateChecker.parse(manifest().toString(),16);assertEquals(17,r.code);assertEquals("https://prangon.lovable.app/downloads/prangon-1.3.1.apk",r.uri().toString());
        assertNull(ReleaseUpdateChecker.parse(manifest().toString(),17));
        assertNull(ReleaseUpdateChecker.parse(manifest().toString(),18));
        assertNull(ReleaseUpdateChecker.parse(new JSONObject().put("enabled",false).toString(),16));
    }
    @Test public void malformedUnsafeAndBounded()throws Exception{
        rejects(manifest().put("enabled","true"));rejects(manifest().put("versionCode","17"));rejects(manifest().put("versionCode",17.1));
        rejects(manifest().put("downloadPath","https://example.invalid/downloads/prangon-1.3.1.apk"));
        rejects(manifest().put("downloadPath","/downloads/../prangon-1.3.1.apk"));
        rejects(manifest().put("downloadPath","/downloads/prangon-1.3.1.apk?redirect=evil"));
        rejects(manifest().put("versionName","../1.3.1"));rejects(manifest().put("sha256","not-a-hash"));
        rejects(manifest().put("sizeBytes",0));rejects(manifest().put("sizeBytes",ReleaseUpdateChecker.MAX_APK+1));
        rejects(manifest().put("releaseNotes",new JSONArray().put("<script>alert(1)</script>")));
        rejects(manifest().put("releaseNotes",new JSONArray().put("x".repeat(201))));
    }
    @Test public void cachedAndSnoozedAndSafeDownload()throws Exception{
        AtomicInteger calls=new AtomicInteger();String json=manifest().toString();SharedPreferences p=prefs();
        ReleaseUpdateChecker c=new ReleaseUpdateChecker(p,16,()->{calls.incrementAndGet();return json;});
        assertNotNull(c.check(NOW));assertEquals(1,calls.get());assertNotNull(c.check(NOW+1000));assertEquals(1,calls.get());
        assertNull(c.download(18,NOW+2000));assertNotNull(c.download(17,NOW+2000));
        assertFalse(c.snooze(18,NOW+2000));assertTrue(c.snooze(17,NOW+2000));assertNull(c.check(NOW+3000));assertNull(c.download(17,NOW+3000));
        ReleaseUpdateChecker recreated=new ReleaseUpdateChecker(p,16,()->{calls.incrementAndGet();return json;});
        assertNull(recreated.check(NOW+4000));assertEquals(1,calls.get());
        assertNotNull(recreated.check(NOW+ReleaseUpdateChecker.SNOOZE_MS+3000));assertEquals(2,calls.get());
        assertNull(recreated.download(17,NOW+ReleaseUpdateChecker.SNOOZE_MS+3000+ReleaseUpdateChecker.CHECK_MS));
    }
    @Test public void offlineCheckBoundedRetryAndNoCandidate()throws Exception{
        AtomicInteger calls=new AtomicInteger();ReleaseUpdateChecker c=new ReleaseUpdateChecker(prefs(),16,()->{calls.incrementAndGet();throw new java.io.IOException("offline");});
        assertNull(c.check(NOW));assertNull(c.download(17,NOW));assertEquals(1,calls.get());
        assertNull(c.check(NOW+10000));assertEquals(1,calls.get());
        assertNull(c.check(NOW+ReleaseUpdateChecker.RETRY_MS+1));assertEquals(2,calls.get());
    }
}
