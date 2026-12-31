package app.prangon.android;
import android.content.Context;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
/** Actual Firebase Android provider. Only compiled in the configured FCM build. */
final class FcmNativePushDriver implements NativePushController.Driver {
 public FcmNativePushDriver(){}
 @Override public void token(Context ctx,NativePushController.Result cb){
  try{
   if(FirebaseApp.getApps(ctx).isEmpty()){cb.complete(null,new IllegalStateException("Firebase not configured"));return;}
   FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task->{
    if(task.isSuccessful()&&task.getResult()!=null)cb.complete(task.getResult(),null);
    else cb.complete(null,task.getException()==null?new IllegalStateException("No registration token"):task.getException());
   });
  }catch(Exception e){cb.complete(null,e);}
 }
 @Override public void autoInit(boolean enable){FirebaseMessaging.getInstance().setAutoInitEnabled(enable);}
 @Override public void deleteToken(){FirebaseMessaging.getInstance().deleteToken();}
}
