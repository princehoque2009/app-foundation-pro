package app.prangon.android;

import android.Manifest;
import android.app.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.webrtc.*;
import org.webrtc.audio.JavaAudioDeviceModule;
import java.util.*;
import java.util.concurrent.*;

/** Native WebRTC voice/video. Connected is driven by the actual peer. User-
 * initiated foreground service keeps an already initialized audio peer alive
 * when Home/lock occurs; outgoing/incoming media is never started in background.
 * Camera is paused when the app becomes hidden. */
final class NativeCalls implements NativeCallForegroundService.Owner {
    static final int CALL_PERMISSION=221;
    private static boolean initialized=false;
    private final Activity activity;private final NativeCallApi api;private final Runnable authExpired;
    private final ExecutorService signaling=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final NativeCallState state=new NativeCallState();
    private final AudioManager audio;
    private final int bg,ink,secondary,card,accent=0xffe83e58;
    private volatile int generation;
    private boolean closed,paused,started,polling,permissionPending,permissionReady,relayFetching,relayAvailable,peerReady,cameraCapturing,answerApplying,remoteReady,published,iceSending,muted,speaker,camEnabled=true,video,caller;
    private String foregroundToken;
    private boolean foregroundPending,foregroundEnabled,userInitiated;
    private long acceptedAt=-1,disconnectedAt=-1,createdAt=-1;
    private String id,other,conversation,name;private NativeCallApi.Invite invite;
    private final ArrayDeque<IceCandidate> localCandidates=new ArrayDeque<>();
    private final List<NativeCallApi.Ice> remoteCandidates=new ArrayList<>();
    private final Set<String> seenIce=new HashSet<>();
    private Dialog dialog;private TextView title,status,muteButton,speakerButton,cameraButton,relayLabel,lifecycleLabel;private LinearLayout content,controls;
    private SurfaceViewRenderer remoteRenderer,localRenderer;private VideoTrack remoteTrack,localVideo;
    private org.webrtc.AudioTrack localAudio;private AudioSource audioSource;private VideoSource videoSource;private SurfaceTextureHelper textureHelper;private CameraVideoCapturer camera;
    private EglBase egl;private PeerConnectionFactory factory;private PeerConnection peer;private Ringtone ringtone;
    private int previousMode=AudioManager.MODE_NORMAL;private boolean previousSpeaker,audioRouted;
    private AudioFocusRequest focusRequest;private final AudioManager.OnAudioFocusChangeListener focus=change->{if(change==AudioManager.AUDIOFOCUS_LOSS)ui.post(()->{if(id!=null)finishLocal("Audio focus lost",true);});};
    private interface Job<T>{T work()throws Exception;}private interface Done<T>{void accept(T value);}
    private final Runnable poll=new Runnable(){public void run(){if(closed||!started)return;tick();schedule();}};
    NativeCalls(Activity activity,SupabaseApi supabase,Runnable authExpired){
        this.activity=activity;api=new NativeCallApi(supabase);this.authExpired=authExpired;
        boolean dark=(activity.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=dark?0xff111215:0xfff7f7f9;ink=dark?0xfff4f3f4:0xff222126;secondary=dark?0xffb4b2b9:0xff726e76;card=dark?0xff22232a:Color.WHITE;
        audio=(AudioManager)activity.getSystemService(Context.AUDIO_SERVICE);
    }
    void start(){if(closed||started)return;started=true;paused=false;tick();schedule();}
    void resume(){if(closed)return;paused=false;if(permissionReady&&id!=null){permissionReady=false;beginMedia();}if(started){tick();schedule();}}
    private boolean canContinueInBackground(){
        return id!=null&&foregroundEnabled&&CallForegroundPolicy.mayContinue(
            NativeCallForegroundService.ready(foregroundToken,this),peer!=null,
            NativeCallForegroundService.micGranted(activity),NativeCallForegroundService.notificationsAvailable(activity),state.phase());
    }
    void pause(){
        paused=true;ui.removeCallbacks(poll);if(permissionPending)return;
        if(id==null)return;
        if(state.phase()==NativeCallState.Phase.INCOMING){resetLocal();return;} // FCM/backend can recover an active ring.
        if(canContinueInBackground()){
            // Keep the existing audio peer and trusted polling. Do not start or
            // restart capture in background, and stop outgoing video immediately.
            pauseCameraForBackground();schedule();return;
        }
        finishLocal("Call ended when app left foreground.",true);
    }
    void close(){if(closed)return;closed=true;ui.removeCallbacksAndMessages(null);if(id!=null)finishLocal("",true);else resetLocal();signaling.shutdown();}
    boolean back(){if(id==null)return false;finishLocal("Call ended",true);return true;}
    void openInvite(String inviteId){
        if(closed)return;if(!started)start();try{SupabaseApi.uuid(inviteId);}catch(Exception e){return;}
        if(id!=null&&id.equals(inviteId))return;if(id!=null){toast("A call is already open.");return;}
        final int g=generation;run(g,()->api.get(inviteId),row->{if(row==null||!row.incoming(api.actor()))toast("This call has ended or expired.");else showIncoming(row);},e->toast("Call invitation unavailable."));
    }
    void startOutgoing(String friend,String conversationId,boolean withVideo,String display){
        if(closed||paused||id!=null){toast("Finish your current call first.");return;}
        try{other=SupabaseApi.uuid(friend);conversation=conversationId==null?null:SupabaseApi.uuid(conversationId);}catch(Exception e){toast("Conversation unavailable.");return;}
        if(other.equals(api.actor()))return;
        id=UUID.randomUUID().toString();userInitiated=true;name=display==null||display.trim().isEmpty()?"Prangon member":display;caller=true;video=withVideo;createdAt=SystemClock.elapsedRealtime();state.begin(false);generation++;polling=false;
        showDialog(false);setStatus("Preparing "+(video?"video":"voice")+" call…");ensurePermissions();
    }
    private void showIncoming(NativeCallApi.Invite row){
        if(closed||paused||id!=null||!row.incoming(api.actor()))return;
        generation++;id=row.id;other=row.caller;conversation=row.conversation;name="Prangon member";video="video".equals(row.type);caller=false;invite=row;published=true;createdAt=SystemClock.elapsedRealtime();state.begin(true);showDialog(true);
        try{ringtone=RingtoneManager.getRingtone(activity,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));if(ringtone!=null)ringtone.play();}catch(Exception ignored){}
        final int g=generation;run(g,()->api.displayName(other),display->{name=display;if(title!=null)title.setText(name);},e->{});
    }
    private void ensurePermissions(){
        List<String> needed=new ArrayList<>();if(activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.RECORD_AUDIO);
        if(video&&activity.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.CAMERA);
        if(!needed.isEmpty()){permissionPending=true;activity.requestPermissions(needed.toArray(new String[0]),CALL_PERMISSION);}else beginMedia();
    }
    boolean handleRequestPermissionsResult(int request,String[] permissions,int[] grants){
        if(request!=CALL_PERMISSION)return false;
        if(closed||id==null||!permissionPending)return true;
        permissionPending=false;boolean granted=grants.length>0;for(int result:grants)granted&=result==PackageManager.PERMISSION_GRANTED;
        if(!granted){finishLocal("Microphone"+(video?" and camera":"")+" permission required.",!caller);return true;}
        // Permission dialogs may return before onResume; defer until visible.
        permissionReady=true;if(!paused)ui.postDelayed(()->{if(!closed&&id!=null&&!paused&&permissionReady){permissionReady=false;beginMedia();}},150);
        return true;
    }
    private void acceptPressed(){
        if(closed||id==null||state.phase()!=NativeCallState.Phase.INCOMING||invite==null)return;
        if(!invite.active()){finishLocal("This call has expired.",false);return;}
        state.prepare();userInitiated=true;cancelIncomingNotice(id);stopRingtone();showDialog(false);setStatus("Preparing call…");ensurePermissions();
    }
    private void beginMedia(){
        if(closed||id==null||paused||!userInitiated||peer!=null||relayFetching||foregroundPending)return;
        if(!NativeCallForegroundService.micGranted(activity)||(video&&!NativeCallForegroundService.cameraGranted(activity))){finishLocal("Required microphone or camera permission is missing.",!caller);return;}
        if(foregroundEnabled){beginNetwork();return;}
        foregroundPending=true;
        foregroundToken=NativeCallForegroundService.arm(activity,this,video,!paused,userInitiated);
        if(foregroundToken==null){
            foregroundPending=false;foregroundOnly();beginNetwork();return;
        }
        final int g=generation;
        ui.postDelayed(()->{
            if(closed||generation!=g||!foregroundPending)return;
            String token=foregroundToken;foregroundToken=null;foregroundPending=false;
            NativeCallForegroundService.stop(activity,token,this);
            if(paused){finishLocal("Call controls were unavailable.",true);return;}
            foregroundOnly();beginNetwork();
        },3500);
    }
    private void foregroundOnly(){
        foregroundEnabled=false;
        if(lifecycleLabel!=null)lifecycleLabel.setText("Background call controls unavailable. Keep Prangon open for this call.");
    }
    @Override public void onCallServiceReady(String token){
        if(closed||id==null||!token.equals(foregroundToken)||!foregroundPending)return;
        foregroundPending=false;
        if(paused){finishLocal("Call setup stopped when Prangon left the foreground.",true);return;}
        foregroundEnabled=true;
        if(lifecycleLabel!=null)lifecycleLabel.setText("Audio can continue while Prangon is minimized. Hang up from the call notification.");
        beginNetwork();
    }
    @Override public void onCallServiceStopped(String token){
        if(closed||!token.equals(foregroundToken))return;
        boolean preparing=foregroundPending;
        foregroundToken=null;foregroundPending=false;foregroundEnabled=false;
        if(id==null)return;
        if(paused){finishLocal("Call controls stopped.",true);return;}
        foregroundOnly();
        if(preparing&&peer==null&&!relayFetching)beginNetwork();
    }
    @Override public void onCallServiceHangup(String token){if(!closed&&id!=null&&token.equals(foregroundToken))finishLocal("Call ended.",true);}
    private void beginNetwork(){
        if(closed||id==null||paused||!userInitiated||peer!=null||relayFetching)return; final int g=generation;final String call=id,remote=other;
        relayFetching=true;setStatus("Preparing network…");
        run(g,()->api.turnCredentials(call,remote),config->{
            relayFetching=false;if(paused||closed||id==null)return;
            if(!NativeCallForegroundService.micGranted(activity)||(video&&!NativeCallForegroundService.cameraGranted(activity))){finishLocal("Required media permission was removed.",true);return;}
            relayAvailable=config.relayAvailable;if(relayLabel!=null)relayLabel.setText(config.diagnosis());
            try{initializePeer(g,config);if(caller)createOffer(g);else{
                if(invite==null||!invite.incoming(api.actor())){finishLocal("Call no longer ringing.",true);return;}
                setRemote(g,new SessionDescription(SessionDescription.Type.OFFER,invite.offer.optString("sdp")),()->createAnswer(g));
            }}catch(Exception|LinkageError e){finishLocal("Couldn't initialize microphone or camera.",!caller);}
        },e->{relayFetching=false;finishLocal("Couldn't prepare the call network.",!caller);});
    }
    private void initializePeer(int token,NativeTurnConfig relay)throws Exception{
        routeAudio();
        synchronized(NativeCalls.class){if(!initialized){PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(activity.getApplicationContext()).setEnableInternalTracer(false).createInitializationOptions());Logging.enableLogToDebugOutput(Logging.Severity.LS_NONE);initialized=true;}}
        egl=EglBase.create();
        JavaAudioDeviceModule adm=JavaAudioDeviceModule.builder(activity.getApplicationContext()).createAudioDeviceModule();
        try{factory=PeerConnectionFactory.builder().setAudioDeviceModule(adm).setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true)).setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())).createPeerConnectionFactory();}
        finally{adm.release();}
        List<PeerConnection.IceServer> servers=new ArrayList<>(Arrays.asList(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()));
        if(relay.relayAvailable)for(NativeTurnConfig.Server server:relay.servers){PeerConnection.IceServer.Builder b=PeerConnection.IceServer.builder(server.urls);if(server.username!=null)b.setUsername(server.username).setPassword(server.credential);servers.add(b.createIceServer());}
        PeerConnection.RTCConfiguration config=new PeerConnection.RTCConfiguration(servers);config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN;config.continualGatheringPolicy=PeerConnection.ContinualGatheringPolicy.GATHER_ONCE;
        peer=factory.createPeerConnection(config,new PeerObserver(token));if(peer==null)throw new IllegalStateException("Peer unavailable");
        audioSource=factory.createAudioSource(new MediaConstraints());localAudio=factory.createAudioTrack("prangon_audio",audioSource);localAudio.setEnabled(!muted);if(peer.addTrack(localAudio,Collections.singletonList("prangon_stream"))==null)throw new IllegalStateException("Audio track unavailable");
        if(video){
            if(remoteRenderer==null||localRenderer==null)throw new IllegalStateException("Video view unavailable");
            remoteRenderer.init(egl.getEglBaseContext(),null);remoteRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT);remoteRenderer.setEnableHardwareScaler(true);
            localRenderer.init(egl.getEglBaseContext(),null);localRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);localRenderer.setMirror(true);localRenderer.setZOrderMediaOverlay(true);
            CameraEnumerator enumerator=Camera2Enumerator.isSupported(activity)?new Camera2Enumerator(activity):new Camera1Enumerator(false);
            String[] names=enumerator.getDeviceNames();for(String n:names)if(enumerator.isFrontFacing(n)){camera=enumerator.createCapturer(n,null);if(camera!=null)break;}
            if(camera==null)for(String n:names){camera=enumerator.createCapturer(n,null);if(camera!=null)break;}
            if(camera==null)throw new IllegalStateException("No camera");textureHelper=SurfaceTextureHelper.create("PrangonCamera",egl.getEglBaseContext());videoSource=factory.createVideoSource(false);camera.initialize(textureHelper,activity.getApplicationContext(),videoSource.getCapturerObserver());if(camEnabled){camera.startCapture(640,480,30);cameraCapturing=true;}
            localVideo=factory.createVideoTrack("prangon_video",videoSource);localVideo.addSink(localRenderer);localVideo.setEnabled(camEnabled);
            if(peer.addTrack(localVideo,Collections.singletonList("prangon_stream"))==null)throw new IllegalStateException("Video track unavailable");
        }
    }
    private MediaConstraints constraints(){MediaConstraints c=new MediaConstraints();c.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio","true"));c.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo",video?"true":"false"));return c;}
    private abstract class Sdp implements SdpObserver{
        final int g;Sdp(int g){this.g=g;}public void onCreateSuccess(SessionDescription value){}public void onSetSuccess(){}
        public void onCreateFailure(String ignored){post(g,()->finishLocal("Call negotiation failed.",true));}public void onSetFailure(String ignored){post(g,()->finishLocal("Call negotiation failed.",true));}
    }
    private void createOffer(int g){
        peer.createOffer(new Sdp(g){public void onCreateSuccess(SessionDescription offer){post(g,()->peer.setLocalDescription(new Sdp(g){public void onSetSuccess(){post(g,()->publishOffer(g,offer));}},offer));}},constraints());
    }
    private void createAnswer(int g){
        peer.createAnswer(new Sdp(g){public void onCreateSuccess(SessionDescription answer){post(g,()->peer.setLocalDescription(new Sdp(g){public void onSetSuccess(){post(g,()->publishAnswer(g,answer));}},answer));}},constraints());
    }
    private void publishOffer(int g,SessionDescription offer){
        final String call=id,receiver=other,conv=conversation,type=video?"video":"audio";
        run(g,()->{NativeCallApi.Invite row=api.create(call,receiver,conv,type,NativeCallApi.sdp("offer",offer.description));if(g!=generation||closed){try{api.finish(call,false,0);}catch(Exception ignored){}}return row;},
            row->{invite=row;published=true;if("ringing".equals(row.status)){state.ringing();setStatus("Ringing…");}else applyInvite(g,row);flushLocal(g);schedule();},e->finishLocal("Couldn't start call. Check your connection or the recipient's availability.",true));
    }
    private void publishAnswer(int g,SessionDescription answer){
        final NativeCallApi.Invite original=invite;final String call=id;
        run(g,()->{NativeCallApi.Invite row=api.accept(original,NativeCallApi.sdp("answer",answer.description));if(g!=generation||closed){try{api.finish(call,false,0);}catch(Exception ignored){}}return row;},
            row->{invite=row;published=true;state.accepted();acceptedAt=SystemClock.elapsedRealtime();if(peerReady)state.peerConnected(acceptedAt);setStatus(state.phase()==NativeCallState.Phase.CONNECTED?"Connected":"Connecting…");flushLocal(g);schedule();},e->finishLocal("Call could not be accepted. It may have expired.",true));
    }
    private void setRemote(int g,SessionDescription description,Runnable after){
        if(peer==null)return;
        peer.setRemoteDescription(new Sdp(g){public void onSetSuccess(){post(g,()->{remoteReady=true;applyRemoteIce();after.run();});}},description);
    }
    private final class PeerObserver implements PeerConnection.Observer{
        private final int g;PeerObserver(int g){this.g=g;}
        public void onSignalingChange(PeerConnection.SignalingState state){}
        public void onIceConnectionChange(PeerConnection.IceConnectionState value){if(value==PeerConnection.IceConnectionState.FAILED)post(g,()->finishLocal(networkFailure(),true));}
        public void onConnectionChange(PeerConnection.PeerConnectionState value){post(g,()->{
            if(value==PeerConnection.PeerConnectionState.CONNECTED){peerReady=true;state.peerConnected(SystemClock.elapsedRealtime());disconnectedAt=-1;if(state.phase()==NativeCallState.Phase.CONNECTED)setStatus("Connected");}
            else if(value==PeerConnection.PeerConnectionState.DISCONNECTED){peerReady=false;state.peerDisconnected();disconnectedAt=SystemClock.elapsedRealtime();setStatus("Reconnecting…");}
            else if(value==PeerConnection.PeerConnectionState.FAILED||value==PeerConnection.PeerConnectionState.CLOSED)finishLocal("Call connection ended.",true);
        });}
        public void onIceConnectionReceivingChange(boolean b){}
        public void onIceGatheringChange(PeerConnection.IceGatheringState value){}
        public void onIceCandidate(IceCandidate c){post(g,()->{if(localCandidates.size()<128){localCandidates.add(c);flushLocal(g);}});}
        public void onIceCandidatesRemoved(IceCandidate[] c){}
        public void onAddStream(MediaStream m){}
        public void onRemoveStream(MediaStream m){}
        public void onDataChannel(DataChannel c){c.close();}
        public void onRenegotiationNeeded(){}
        public void onTrack(RtpTransceiver transceiver){MediaStreamTrack track=transceiver.getReceiver().track();post(g,()->attachRemote(track));}
        public void onAddTrack(RtpReceiver receiver,MediaStream[] streams){MediaStreamTrack track=receiver.track();post(g,()->attachRemote(track));}
    }
    private void attachRemote(MediaStreamTrack track){
        if(track instanceof org.webrtc.AudioTrack)track.setEnabled(true);
        if(track instanceof VideoTrack&&remoteRenderer!=null){if(remoteTrack==track)return;if(remoteTrack!=null)remoteTrack.removeSink(remoteRenderer);remoteTrack=(VideoTrack)track;remoteTrack.addSink(remoteRenderer);}
    }
    private void flushLocal(int g){
        if(!published||iceSending||localCandidates.isEmpty()||id==null||closed)return;
        IceCandidate candidate=localCandidates.peek();final String call=id;iceSending=true;
        run(g,()->{api.sendIce(call,candidate.sdp,candidate.sdpMid,candidate.sdpMLineIndex);return true;},
            result->{iceSending=false;localCandidates.poll();flushLocal(g);},e->{iceSending=false;}); // next poll retries same candidate, server deduplicates
    }
    private void applyRemoteIce(){if(!remoteReady||peer==null)return;for(NativeCallApi.Ice row:remoteCandidates){peer.addIceCandidate(new IceCandidate(row.mid,row.index,row.candidate));}remoteCandidates.clear();}
    private void applyInvite(int g,NativeCallApi.Invite row){
        if(row==null||!row.active()){finishLocal("Call ended or expired.",false);return;}
        if(!id.equals(row.id)||!other.equals(row.other(api.actor())))throw new SecurityException("Unexpected call");
        invite=row;
        if("accepted".equals(row.status)){
            boolean was=state.phase()==NativeCallState.Phase.CONNECTED||state.phase()==NativeCallState.Phase.RECONNECTING||state.phase()==NativeCallState.Phase.CONNECTING;
            state.accepted();if(acceptedAt<0)acceptedAt=SystemClock.elapsedRealtime();if(peerReady)state.peerConnected(SystemClock.elapsedRealtime());if(!was)setStatus(state.phase()==NativeCallState.Phase.CONNECTED?"Connected":"Connecting…");
            if(caller&&!remoteReady&&!answerApplying&&NativeCallApi.validSdp(row.answer,"answer")){answerApplying=true;setRemote(g,new SessionDescription(SessionDescription.Type.ANSWER,row.answer.optString("sdp")),()->answerApplying=false);}
        }
    }
    private static final class PollResult {final NativeCallApi.Invite row;final List<NativeCallApi.Ice> ice;PollResult(NativeCallApi.Invite row,List<NativeCallApi.Ice> ice){this.row=row;this.ice=ice;}}
    private void tick(){
        if(closed)return;
        if(paused&&!canContinueInBackground()){if(id!=null)finishLocal("Background call controls or microphone permission unavailable.",true);return;}
        if(polling)return;
        final int g=generation;long now=SystemClock.elapsedRealtime();
        if(id!=null){
            if(peer!=null&&!NativeCallForegroundService.micGranted(activity)){finishLocal("Microphone permission was removed.",true);return;}
            if(cameraCapturing&&!NativeCallForegroundService.cameraGranted(activity)){pauseCameraForBackground();if(id==null)return;}
            if(acceptedAt>=0&&now-acceptedAt>=21600000){finishLocal("Call time limit reached.",true);return;}
            if(state.phase()==NativeCallState.Phase.CONNECTED){int d=state.duration(now);setStatus(String.format(Locale.US,"%02d:%02d",d/60,d%60));}
            if(disconnectedAt>=0&&now-disconnectedAt>15000){finishLocal("Connection lost.",true);return;}
            if(acceptedAt>=0&&state.phase()!=NativeCallState.Phase.CONNECTED&&state.phase()!=NativeCallState.Phase.RECONNECTING&&now-acceptedAt>45000){finishLocal(networkFailure(),true);return;}
            if(createdAt>=0&&acceptedAt<0&&now-createdAt>65000){finishLocal("No answer.",true);return;}
            if(!published)return;final String call=id,remote=other;polling=true;
            run(g,()->{NativeCallApi.Invite row=api.get(call);return new PollResult(row,row!=null&&row.active()?api.ice(call,remote):Collections.emptyList());},
                result->{polling=false;applyInvite(g,result.row);if(id==null)return;for(NativeCallApi.Ice ice:result.ice)if(seenIce.add(ice.id))remoteCandidates.add(ice);applyRemoteIce();flushLocal(g);},e->{polling=false;});
        }else if(!permissionPending&&!paused){
            polling=true;run(g,api::incoming,rows->{polling=false;if(!rows.isEmpty())showIncoming(rows.get(0));},e->{polling=false;});
        }
    }
    private void schedule(){ui.removeCallbacks(poll);if(!closed&&started&&(!paused||id!=null))ui.postDelayed(poll,id==null?4000:2000);}
    private void finishLocal(String message,boolean notifyServer){
        if(id==null)return;final String call=id;final boolean decline=!caller&&(state.phase()==NativeCallState.Phase.INCOMING||state.phase()==NativeCallState.Phase.PREPARING)&&acceptedAt<0;final int duration=state.duration(SystemClock.elapsedRealtime());final boolean sent=published;
        cancelIncomingNotice(call);state.finish();resetLocal();if(!message.isEmpty()&&!closed)toast(message);
        if(notifyServer&&(sent||!decline))try{signaling.execute(()->{try{api.finish(call,decline,duration);}catch(Exception ignored){}});}catch(RejectedExecutionException ignored){}
        schedule();
    }
    private void resetLocal(){
        generation++;polling=false;permissionPending=false;permissionReady=false;relayFetching=false;relayAvailable=false;peerReady=false;
        String token=foregroundToken;foregroundToken=null;foregroundPending=false;foregroundEnabled=false;userInitiated=false;
        stopRingtone();disposeMedia();NativeCallForegroundService.stop(activity,token,this);Dialog existing=dialog;dialog=null;if(existing!=null)try{existing.dismiss();}catch(Exception ignored){}
        id=null;other=null;conversation=null;invite=null;createdAt=-1;acceptedAt=-1;disconnectedAt=-1;published=false;answerApplying=false;remoteReady=false;iceSending=false;localCandidates.clear();remoteCandidates.clear();seenIce.clear();state.idle();muted=false;camEnabled=true;status=null;title=null;controls=null;lifecycleLabel=null;
    }
    private void disposeMedia(){
        // Stop actual capture before releasing native surfaces.
        if(camera!=null){if(cameraCapturing)try{camera.stopCapture();}catch(Exception ignored){}cameraCapturing=false;try{camera.dispose();}catch(Exception ignored){}camera=null;}
        if(localVideo!=null&&localRenderer!=null)try{localVideo.removeSink(localRenderer);}catch(Exception ignored){}
        if(remoteTrack!=null&&remoteRenderer!=null)try{remoteTrack.removeSink(remoteRenderer);}catch(Exception ignored){}remoteTrack=null;
        if(peer!=null){try{peer.close();peer.dispose();}catch(Exception ignored){}peer=null;}
        if(localVideo!=null){try{localVideo.dispose();}catch(Exception ignored){}localVideo=null;}
        if(localAudio!=null){try{localAudio.dispose();}catch(Exception ignored){}localAudio=null;}
        if(videoSource!=null){try{videoSource.dispose();}catch(Exception ignored){}videoSource=null;}
        if(audioSource!=null){try{audioSource.dispose();}catch(Exception ignored){}audioSource=null;}
        if(textureHelper!=null){try{textureHelper.dispose();}catch(Exception ignored){}textureHelper=null;}
        if(localRenderer!=null){try{localRenderer.release();}catch(Exception ignored){}localRenderer=null;}
        if(remoteRenderer!=null){try{remoteRenderer.release();}catch(Exception ignored){}remoteRenderer=null;}
        if(factory!=null){try{factory.dispose();}catch(Exception ignored){}factory=null;}
        if(egl!=null){try{egl.release();}catch(Exception ignored){}egl=null;}restoreAudio();
    }
    private void routeAudio(){
        if(audio==null)return;previousMode=audio.getMode();previousSpeaker=audio.isSpeakerphoneOn();audioRouted=true;audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
        if(Build.VERSION.SDK_INT>=26){focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener(focus).build();if(audio.requestAudioFocus(focusRequest)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IllegalStateException("Audio focus unavailable");}
        else if(audio.requestAudioFocus(focus,AudioManager.STREAM_VOICE_CALL,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IllegalStateException("Audio focus unavailable");
        speaker=video;applySpeaker();
    }
    private void applySpeaker(){if(audio==null)return;try{if(Build.VERSION.SDK_INT>=31){int kind=speaker?AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;boolean selected=false;for(AudioDeviceInfo d:audio.getAvailableCommunicationDevices())if(d.getType()==kind){selected=audio.setCommunicationDevice(d);break;}if(!selected)audio.clearCommunicationDevice();}else audio.setSpeakerphoneOn(speaker);}catch(Exception ignored){}if(speakerButton!=null)speakerButton.setText(speaker?"Speaker on":"Speaker");}
    private void restoreAudio(){if(!audioRouted||audio==null)return;audioRouted=false;try{if(Build.VERSION.SDK_INT>=31)audio.clearCommunicationDevice();else audio.setSpeakerphoneOn(previousSpeaker);audio.setMode(previousMode);if(Build.VERSION.SDK_INT>=26&&focusRequest!=null)audio.abandonAudioFocusRequest(focusRequest);else audio.abandonAudioFocus(focus);}catch(Exception ignored){}focusRequest=null;}
    private void pauseCameraForBackground(){
        if(!video)return;
        camEnabled=false;
        if(localVideo!=null)localVideo.setEnabled(false);
        if(camera!=null&&cameraCapturing){try{camera.stopCapture();cameraCapturing=false;}catch(Exception e){finishLocal("Camera could not be safely paused.",true);return;}}
        if(cameraButton!=null)cameraButton.setText("Camera off");
        if(lifecycleLabel!=null)lifecycleLabel.setText("Audio continues. Camera paused while minimized; tap Camera to resume it when you return.");
    }
    private void toggleCamera(){
        if(!camEnabled&&!CallForegroundPolicy.cameraMayStart(!paused,true,NativeCallForegroundService.cameraGranted(activity))){toast("Camera requires Prangon to be visible and permission granted.");return;}
        camEnabled=!camEnabled;try{if(camera!=null){if(camEnabled&&!cameraCapturing){camera.startCapture(640,480,30);cameraCapturing=true;}else if(!camEnabled&&cameraCapturing){camera.stopCapture();cameraCapturing=false;}}if(localVideo!=null)localVideo.setEnabled(camEnabled);}catch(Exception e){camEnabled=false;if(localVideo!=null)localVideo.setEnabled(false);toast("Camera unavailable.");}if(cameraButton!=null)cameraButton.setText(camEnabled?"Camera":"Camera off");
    }
    private void cancelIncomingNotice(String call){
        if(call==null)return;
        try{NotificationManager manager=activity.getSystemService(NotificationManager.class);if(manager!=null)manager.cancel("call:"+call,1);}catch(RuntimeException ignored){}
    }
    private void stopRingtone(){if(ringtone!=null){try{ringtone.stop();}catch(Exception ignored){}ringtone=null;}}
    private void showDialog(boolean incoming){
        if(dialog!=null){try{dialog.dismiss();}catch(Exception ignored){}}
        dialog=new Dialog(activity,android.R.style.Theme_Material_NoActionBar);dialog.setCancelable(false);content=column();content.setPadding(dp(20),dp(36),dp(20),dp(24));content.setBackgroundColor(bg);content.setGravity(Gravity.CENTER_HORIZONTAL);
        title=label(name==null?"Prangon member":name,29,ink,true);title.setGravity(Gravity.CENTER);add(content,title);space(content,9);status=label(incoming?(video?"Incoming video call":"Incoming voice call"):"Preparing call…",16,secondary,false);status.setGravity(Gravity.CENTER);add(content,status);space(content,8);relayLabel=label(incoming?"":"Checking relay availability…",11,secondary,false);relayLabel.setGravity(Gravity.CENTER);add(content,relayLabel);space(content,7);
        if(video&&!incoming){FrameLayout frame=new FrameLayout(activity);frame.setBackgroundColor(Color.BLACK);remoteRenderer=new SurfaceViewRenderer(activity);frame.addView(remoteRenderer,new FrameLayout.LayoutParams(-1,-1));localRenderer=new SurfaceViewRenderer(activity);FrameLayout.LayoutParams local=new FrameLayout.LayoutParams(dp(104),dp(145),Gravity.END|Gravity.TOP);local.setMargins(dp(9),dp(9),dp(9),dp(9));frame.addView(localRenderer,local);content.addView(frame,new LinearLayout.LayoutParams(-1,0,1));}
        else{TextView icon=label(name==null||name.isEmpty()?"P":new String(Character.toChars(name.codePointAt(0))).toUpperCase(Locale.ROOT),52,Color.WHITE,true);icon.setGravity(Gravity.CENTER);icon.setBackground(shape(accent,100));content.addView(icon,new LinearLayout.LayoutParams(dp(110),dp(110)));content.addView(new View(activity),new LinearLayout.LayoutParams(1,0,1));}
        controls=row();controls.setGravity(Gravity.CENTER);if(incoming){controls.addView(button("Decline",0xffd23e4d,()->finishLocal("Call declined.",true)),new LinearLayout.LayoutParams(0,dp(57),1));wide(controls,12);controls.addView(button("Answer",0xff238d57,this::acceptPressed),new LinearLayout.LayoutParams(0,dp(57),1));}
        else{muteButton=button("Mute",card,()->{muted=!muted;if(localAudio!=null)localAudio.setEnabled(!muted);muteButton.setText(muted?"Unmute":"Mute");});speakerButton=button("Speaker",card,()->{speaker=!speaker;applySpeaker();});controls.addView(muteButton,new LinearLayout.LayoutParams(0,dp(55),1));wide(controls,8);controls.addView(speakerButton,new LinearLayout.LayoutParams(0,dp(55),1));if(video){wide(controls,8);cameraButton=button("Camera",card,this::toggleCamera);controls.addView(cameraButton,new LinearLayout.LayoutParams(0,dp(55),1));}}
        add(content,controls);space(content,12);
        if(!incoming){add(content,button("End call",0xffd23e4d,()->finishLocal("Call ended.",true)));space(content,8);}
        lifecycleLabel=label(incoming?"Answer in Prangon to start media.":"Preparing call controls…",11,secondary,false);
        lifecycleLabel.setGravity(Gravity.CENTER);add(content,lifecycleLabel);
        dialog.setContentView(content);dialog.show();Window w=dialog.getWindow();if(w!=null){w.setLayout(-1,-1);w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);w.setStatusBarColor(bg);w.setNavigationBarColor(bg);}
    }
    private String networkFailure(){return relayAvailable?"Could not establish the call. Try another network.":"Could not connect without a relay. Try another network.";}
    private void setStatus(String value){if(status!=null)status.setText(value);}
    private int dp(float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView button(String name,int color,Runnable click){TextView b=label(name,15,color==card?ink:Color.WHITE,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(50));b.setPadding(dp(10),dp(12),dp(10),dp(12));b.setBackground(shape(color,24));b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->click.run());return b;}
    private void add(LinearLayout parent,View v){parent.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void space(LinearLayout l,int h){l.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(h)));}
    private void wide(LinearLayout l,int w){l.addView(new View(activity),new LinearLayout.LayoutParams(dp(w),1));}
    private void toast(String value){if(!closed&&!activity.isFinishing())Toast.makeText(activity,value,Toast.LENGTH_SHORT).show();}
    private void post(int g,Runnable task){ui.post(()->{if(!closed&&generation==g&&id!=null&&!activity.isFinishing())task.run();});}
    private <T> void run(int g,Job<T> job,Done<T> done,Done<Exception> fail){
        if(closed)return;try{signaling.execute(()->{try{T value=job.work();ui.post(()->{if(!closed&&generation==g&&!activity.isFinishing())done.accept(value);});}
            catch(Exception e){ui.post(()->{if(closed||generation!=g||activity.isFinishing())return;if(e instanceof SupabaseApi.ApiError&&((SupabaseApi.ApiError)e).status==401){close();if(authExpired!=null)authExpired.run();}else fail.accept(e);});}});}catch(RejectedExecutionException ignored){}
    }
}
