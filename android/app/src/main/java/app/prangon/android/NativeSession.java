package app.prangon.android;
import android.content.Context;
/** One auth client per app process. Activity and Firebase service never race
 * separately loaded refresh tokens. Only encrypted store persists them. */
final class NativeSession {
 private static SupabaseApi client;
 static synchronized SupabaseApi get(Context ctx){
  if(client==null)client=new SupabaseApi(new SecureSessionStore(ctx.getApplicationContext()));
  return client;
 }
}
