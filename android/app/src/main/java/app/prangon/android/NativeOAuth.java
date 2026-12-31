package app.prangon.android;
import android.net.Uri;
import android.util.Base64;
import java.security.MessageDigest;
import java.security.SecureRandom;
/** Single pending PKCE flow, in memory only. An interrupted process restarts the request. */
final class NativeOAuth {
    static final class Pending {
        final String verifier,challenge;
        final boolean recovery;
        final long deadline;
        Pending(String verifier,String challenge,boolean recovery){this.verifier=verifier;this.challenge=challenge;this.recovery=recovery;this.deadline=System.currentTimeMillis()+15*60_000L;}
    }
    private Pending pending;
    private static String b64(byte[] value){return Base64.encodeToString(value,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);}
    Pending begin(boolean recovery)throws Exception{
        if(!NativeAuthConfig.APP_CALLBACK_ENABLED)throw new IllegalStateException("App callback is not configured.");
        byte[] nonce=new byte[32];new SecureRandom().nextBytes(nonce);String verifier=b64(nonce);
        return pending=new Pending(verifier,b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII"))),recovery);
    }
    Uri google()throws Exception{
        if(!NativeAuthConfig.GOOGLE_PROVIDER_ENABLED)throw new IllegalStateException("Google sign-in is not configured.");
        Pending p=begin(false);return Uri.parse(SupabaseApi.BASE+"/auth/v1/authorize").buildUpon()
          .appendQueryParameter("provider","google").appendQueryParameter("redirect_to",NativeAuthConfig.CALLBACK)
          .appendQueryParameter("code_challenge",p.challenge).appendQueryParameter("code_challenge_method","s256").build();
    }
    Pending consume(Uri uri)throws Exception{
        if(!NativeAuthConfig.APP_CALLBACK_ENABLED||uri==null||!"app.prangon.android".equals(uri.getScheme())||!"auth".equals(uri.getHost())||!"/callback".equals(uri.getPath())||uri.getPort()!=-1||uri.getUserInfo()!=null||uri.getFragment()!=null)throw new IllegalArgumentException("Invalid sign-in link.");
        Pending p=pending;pending=null;if(p==null||p.deadline<System.currentTimeMillis())throw new IllegalArgumentException("Sign-in request expired. Try again on this device.");
        String code=uri.getQueryParameter("code");if(code==null||code.length()>600||code.isEmpty())throw new IllegalArgumentException("The sign-in link did not contain a valid code.");
        return p;
    }
    void clear(){pending=null;}
}
