package app.prangon.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * Native Android media browser and public-photo story composer.
 * No WebView. All database calls use the signed-in viewer's Supabase session.
 * Close Friends / other restricted media are intentionally not loaded until a
 * separate native signed-URL path is implemented and verified.
 */
final class NativeMedia {
    static final int PHOTO_REQUEST = 89;
    private static final int MAX_PHOTO = 20 * 1024 * 1024;
    private static final int MAX_IMAGE_DOWNLOAD = 12 * 1024 * 1024;
    private static final int STORY_LIMIT = 100;
    private static final int REEL_LIMIT = 30;
    private final Activity activity;
    private final SupabaseApi api;
    private final ExecutorService io;
    private final NativeCreator creator;
    private final NativeMusicCatalog musicCatalog;
    private final NativeMusicPlayer storyPlayer;
    private final ExecutorService images = Executors.newFixedThreadPool(2);
    private final boolean dark;
    private final int accent=0xffed3e53,bg,card,text,secondary,border,soft,accentSoft;
    private Dialog dialog;
    private LinearLayout root,toolbar,body;
    private VideoView player;
    private MediaController controller;
    private volatile int generation;
    private boolean closed,storyMode=true,publishing,postMode;
    private String currentPostId;
    private String sessionUser,pickerUser;
    private int currentIndex;
    private List<MediaItem> items = Collections.emptyList();
    private final Set<String> recordedViews = new HashSet<>();

    NativeMedia(Activity a,SupabaseApi api,ExecutorService io){
        this.activity=a;this.api=api;this.io=io;this.creator=new NativeCreator(a,api,io);this.musicCatalog=new NativeMusicCatalog(a);this.storyPlayer=new NativeMusicPlayer(a,musicCatalog);
        dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=dark?0xff121216:0xfff7f6f5;card=dark?0xff202024:0xffffffff;text=dark?0xfff2f1f1:0xff252226;
        secondary=dark?0xffa5a3ae:0xff756e75;border=dark?0xff343239:0xffe8e3e2;soft=dark?0xff29272d:0xfff0eded;
        accentSoft=dark?0xff42242d:0xffffe7ea;
    }

    /** Attach to the host Home ScrollView. The host owns the outer navigation. */
    View entryRow(){
        LinearLayout outer=column();outer.setPadding(dp(13),dp(12),dp(13),dp(13));outer.setBackground(shape(card,18,border));
        TextView title=label("Stories & Reels",17,text,true);add(outer,title);gap(outer,9);
        LinearLayout buttons=row();
        TextView stories=button("Stories",false,this::showStories),reels=button("Reels",false,this::showReels);
        buttons.addView(stories,new LinearLayout.LayoutParams(0,dp(46),1));hgap(buttons,8);buttons.addView(reels,new LinearLayout.LayoutParams(0,dp(46),1));add(outer,buttons);
        gap(outer,8);add(outer,button("Create post, story or reel",false,()->showCreator("post")));
        return outer;
    }

    void showStories(){open(true,null);}
    void showReels(){open(false,null);}
    void showCreator(String mode){dismiss();creator.show(mode);}
    void setOnShared(Runnable r){creator.setOnShared(r);}
    void showPost(String id){try{open(false,SupabaseApi.uuid(id));}catch(Exception ex){message("Post unavailable");}}
    /** Pauses video when the host loses foreground. Playback resumes only by user control. */
    void pause(){creator.pause();storyPlayer.stop();if(player!=null){try{player.pause();}catch(Exception ignored){}}}
    /** Host must call before a sign-out/account switch. */
    void clear(){
        dismiss();creator.clear();sessionUser=null;pickerUser=null;items=Collections.emptyList();recordedViews.clear();
    }
    /** Host must call from onDestroy; this does not shut down the host executor. */
    void close(){closed=true;clear();creator.close();images.shutdownNow();}

    private void open(boolean stories,String postId){
        if(closed||activity.isFinishing())return;
        if(!api.signedIn()){message("Sign in to view Prangon media.");return;}
        dismiss();creator.clear();storyMode=stories;postMode=postId!=null;currentPostId=postId;sessionUser=api.userId();currentIndex=0;
        dialog=new Dialog(activity,android.R.style.Theme_Material_NoActionBar);
        root=column();root.setBackgroundColor(bg);
        toolbar=row();toolbar.setPadding(dp(14),dp(8),dp(14),dp(8));add(root,toolbar);
        body=column();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        dialog.setContentView(root);
        dialog.setOnDismissListener(d->{if(dialog==d){stopPlayer();dialog=null;generation++;root=null;toolbar=null;body=null;pickerUser=null;items=Collections.emptyList();publishing=false;}});
        dialog.show();Window window=dialog.getWindow();
        if(window!=null){
            window.setLayout(-1,-1);window.setStatusBarColor(bg);window.setNavigationBarColor(bg);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if(Build.VERSION.SDK_INT>=30){
                window.setDecorFitsSystemWindows(false);
                WindowInsetsController bar=window.getInsetsController();if(bar!=null)bar.setSystemBarsAppearance(dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                root.setOnApplyWindowInsetsListener((v,insets)->{
                    Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                    v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return WindowInsets.CONSUMED;
                });root.requestApplyInsets();
            }
        }
        if(postMode)loadPost(postId);else load(stories);
    }

    private void dismiss(){
        generation++;stopPlayer();Dialog old=dialog;dialog=null;
        if(old!=null){try{old.dismiss();}catch(Exception ignored){}}
        root=null;toolbar=null;body=null;pickerUser=null;items=Collections.emptyList();publishing=false;
    }
    private boolean active(int token,String viewer){
        return !closed&&dialog!=null&&dialog.isShowing()&&!activity.isFinishing()&&token==generation
            &&viewer!=null&&viewer.equals(sessionUser)&&viewer.equals(api.userId());
    }
    private void toolbar(String title,Runnable back,boolean browser){
        toolbar.removeAllViews();TextView close=button("‹",false,back);close.setContentDescription(browser?"Close media":"Back to list");toolbar.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));hgap(toolbar,11);
        TextView heading=label(title,22,text,true);toolbar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView refresh=button("Refresh",false,()->{if(postMode)loadPost(currentPostId);else load(storyMode);});toolbar.addView(refresh,new LinearLayout.LayoutParams(-2,dp(44)));
    }
    private void loading(String message){
        stopPlayer();body.removeAllViews();LinearLayout box=column();box.setGravity(Gravity.CENTER);box.setPadding(dp(24),dp(25),dp(24),dp(25));body.addView(box,new LinearLayout.LayoutParams(-1,-1));
        ProgressBar p=new ProgressBar(activity);p.setIndeterminateTintList(ColorStateList.valueOf(accent));box.addView(p,new LinearLayout.LayoutParams(dp(34),dp(34)));gap(box,12);TextView l=label(message,14,secondary,false);l.setGravity(Gravity.CENTER);add(box,l);
    }
    private void fail(String title,String detail,Runnable retry){
        stopPlayer();body.removeAllViews();LinearLayout box=column();box.setGravity(Gravity.CENTER);box.setPadding(dp(22),dp(30),dp(22),dp(30));body.addView(box,new LinearLayout.LayoutParams(-1,-1));
        TextView h=label(title,21,text,true);h.setGravity(Gravity.CENTER);add(box,h);gap(box,9);
        TextView desc=label(detail,14,secondary,false);desc.setGravity(Gravity.CENTER);add(box,desc);
        if(retry!=null){gap(box,18);add(box,button("Try again",true,retry));}
        gap(box,7);add(box,button("Close",false,this::dismiss));
    }
    private void load(boolean stories){
        if(dialog==null)return;storyMode=stories;int token=++generation;String viewer=sessionUser;
        toolbar(stories?"Stories":"Reels",this::dismiss,true);loading(stories?"Loading stories…":"Loading reels…");
        try{io.execute(()->{
            try{
                List<MediaItem> result=stories?fetchStories(api):fetchReels(api);
                activity.runOnUiThread(()->{if(!active(token,viewer))return;items=result;currentIndex=0;
                    if(stories||result.isEmpty())showList();else showItem(0);});
            }catch(Exception ex){activity.runOnUiThread(()->{if(active(token,viewer))fail("Couldn't load "+(stories?"stories":"reels"),safeError(ex),()->load(stories));});}
        });}catch(RejectedExecutionException ignored){}
    }

    private void loadPost(String id){
        if(dialog==null)return;postMode=true;storyMode=false;currentPostId=id;int token=++generation;String viewer=sessionUser;
        toolbar("Post",this::dismiss,true);loading("Loading post media…");
        try{io.execute(()->{try{JSONObject post=NativeContentApi.post(api,id);ArrayList<MediaItem> result=new ArrayList<>();for(JSONObject m:NativeContentApi.postAssets(post))result.add(new MediaItem(post,string(post,"user_id"),string(m,"media_url"),string(m,"media_type"),false));activity.runOnUiThread(()->{if(active(token,viewer)){items=result;if(items.isEmpty())fail("No media","This post has no available attachments.",null);else showItem(0);}});}catch(Exception ex){activity.runOnUiThread(()->{if(active(token,viewer))fail("Post unavailable",safeError(ex),()->loadPost(id));});}});}catch(RejectedExecutionException ignored){}
    }
    private LinearLayout scrollContent(){
        body.removeAllViews();ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(true);
        LinearLayout content=column();content.setPadding(dp(15),dp(7),dp(15),dp(20));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));return content;
    }
    private void showList(){
        if(dialog==null)return;generation++;stopPlayer();
        toolbar(postMode?"Post media":storyMode?"Stories":"Reels",this::dismiss,true);
        LinearLayout content=scrollContent();
        if(!postMode){add(content,button(storyMode?"+ New story":"+ New reel",true,()->showCreator(storyMode?"story":"reel")));gap(content,9);}
        add(content,label(postMode?"Attachments":storyMode?"Active stories":"Recent reels",18,text,true));gap(content,4);
        add(content,label("Close Friends media opens through viewer-only short-lived signed access.",12,secondary,false));gap(content,13);
        if(items.isEmpty()){LinearLayout empty=column();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(20),dp(35),dp(20),dp(35));empty.setBackground(shape(card,18,border));add(empty,label(postMode?"No media":storyMode?"No active stories":"No reels yet",17,text,true));gap(empty,7);add(empty,label("Refresh later to see new media.",13,secondary,false));add(content,empty);return;}
        final int token=generation;final String viewer=sessionUser;
        for(int i=0;i<items.size();i++){
            final int index=i;MediaItem item=items.get(i);
            LinearLayout cell=row();cell.setPadding(dp(11),dp(10),dp(11),dp(10));cell.setBackground(shape(card,15,border));cell.setMinimumHeight(dp(75));
            FrameLayout thumb=new FrameLayout(activity);thumb.setBackground(shape(soft,11,0));thumb.setClipToOutline(true);cell.addView(thumb,new LinearLayout.LayoutParams(dp(54),dp(54)));
            if(!item.restricted&&"image".equals(item.kind)){ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.addView(image,new FrameLayout.LayoutParams(-1,-1));loadImage(image,item.url,token,viewer,null);}
            else{TextView mark=label(item.restricted?"★":"▶",22,item.restricted?accent:text,true);mark.setGravity(Gravity.CENTER);thumb.addView(mark,new FrameLayout.LayoutParams(-1,-1));}
            hgap(cell,12);LinearLayout names=column();add(names,label(item.name,15,text,true));gap(names,4);add(names,label((item.restricted?"Close Friends · ":"")+(postMode?"Attachment":storyMode?("video".equals(item.kind)?"Video story":"Photo story"):"Reel")+(item.date.isEmpty()?"":" · "+item.date),12,secondary,false));
            if(!item.caption.isEmpty()&&!storyMode){TextView caption=label(item.caption,12,secondary,false);caption.setMaxLines(2);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);gap(names,4);add(names,caption);}
            cell.addView(names,new LinearLayout.LayoutParams(0,-2,1));TextView chevron=label("›",24,secondary,false);cell.addView(chevron,new LinearLayout.LayoutParams(-2,-2));
            cell.setClickable(true);cell.setFocusable(true);cell.setContentDescription("View "+item.name+(storyMode?" story":" reel"));cell.setOnClickListener(v->showItem(index));add(content,cell);gap(content,7);
        }
    }

    private void showItem(int index){
        if(dialog==null||index<0||index>=items.size())return;
        MediaItem item=items.get(index);if(storyMode&&item.expired()){message("This story has expired.");load(true);return;}
        if(item.restricted){int token=++generation;String viewer=sessionUser,contentKind=storyMode?"story":"post";toolbar("Close Friends",this::showList,false);loading("Authorizing private media…");try{io.execute(()->{try{String signed=NativeContentApi.resolve(api,viewer,item.url,item.visibility,item.owner,contentKind,item.id);activity.runOnUiThread(()->{if(active(token,viewer))renderItem(index,signed);});}catch(Exception ex){activity.runOnUiThread(()->{if(active(token,viewer))fail("Private media unavailable",safeError(ex),()->showItem(index));});}});}catch(RejectedExecutionException ignored){}return;}
        renderItem(index,item.url);
    }
    private void renderItem(int index,String playbackUrl){
        if(dialog==null||index<0||index>=items.size())return;
        MediaItem item=items.get(index);currentIndex=index;int token=++generation;String viewer=sessionUser;stopPlayer();
        toolbar(postMode?"Post":storyMode?"Story":"Reel",this::showList,false);
        LinearLayout content=scrollContent();
        LinearLayout author=row();TextView initials=label(item.name.substring(0,Math.min(item.name.length(),1)).toUpperCase(Locale.US),18,accent,true);initials.setGravity(Gravity.CENTER);initials.setBackground(shape(accentSoft,99,0));author.addView(initials,new LinearLayout.LayoutParams(dp(43),dp(43)));hgap(author,10);
        LinearLayout who=column();add(who,label(item.name,16,text,true));gap(who,4);add(who,label((item.restricted?"★ Close Friends · ":"")+item.date,12,secondary,false));author.addView(who,new LinearLayout.LayoutParams(0,-2,1));author.addView(label((index+1)+" / "+items.size(),12,secondary,true),new LinearLayout.LayoutParams(-2,-2));add(content,author);gap(content,10);
        FrameLayout frame=new FrameLayout(activity);frame.setBackground(shape(0xff101014,16,0));frame.setClipToOutline(true);
        android.util.DisplayMetrics dm=activity.getResources().getDisplayMetrics();
        int available=Math.max(dp(248),dm.widthPixels-dp(30));
        int maxHeight=Math.max(dp(220),(int)(dm.heightPixels*.58));
        int mediaWidth=Math.min(available,Math.round(maxHeight*9f/16f)),mediaHeight=Math.round(mediaWidth*16f/9f);
        LinearLayout.LayoutParams frameLp=new LinearLayout.LayoutParams(mediaWidth,mediaHeight);frameLp.gravity=Gravity.CENTER_HORIZONTAL;content.addView(frame,frameLp);
        final NativeMusicCatalog.Selection soundtrack=storyMode?musicCatalog.story(item.row.optJSONObject("sticker_data"),1):null;
        final boolean[] musicReady={false};final int[] musicClip={NativeMusicMetadata.PHOTO_CLIP};
        final NativeMusicPlayer.Position[] videoPosition={null};
        final TextView musicControl=soundtrack==null?null:button("♫ "+soundtrack.track.title,false,()->{});
        Runnable startMusic=()->{if(soundtrack==null||!musicReady[0]||!active(token,viewer))return;
            storyPlayer.play(soundtrack,musicClip[0],videoPosition[0],(playing,error)->{if(active(token,viewer)){musicControl.setText(playing?"Stop music · "+soundtrack.track.title:"♫ Play "+soundtrack.track.title);if(error!=null)message(error);}});
        };
        if(musicControl!=null){musicControl.setEnabled(false);musicControl.setOnClickListener(v->{if(storyPlayer.playing())storyPlayer.stop();else startMusic.run();});}
        final ProgressBar progress=new ProgressBar(activity);ProgressBar spinner=progress;spinner.setIndeterminateTintList(ColorStateList.valueOf(0xfff2f1f1));
        FrameLayout.LayoutParams spinLp=new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER);
        if("image".equals(item.kind)){
            ImageView photo=new ImageView(activity);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);frame.addView(photo,new FrameLayout.LayoutParams(-1,-1));frame.addView(spinner,spinLp);
            loadImage(photo,playbackUrl,token,viewer,success->{spinner.setVisibility(View.GONE);if(success){if(storyMode){recordView(item,viewer);if(musicControl!=null){musicReady[0]=true;musicControl.setEnabled(true);startMusic.run();}}}else mediaProblem(frame,"Couldn't load this photo.",()->showItem(index));});
        }else{
            VideoView video=new VideoView(activity);player=video;
            frame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));frame.addView(spinner,spinLp);
            controller=new MediaController(activity);controller.setAnchorView(video);video.setMediaController(controller);
            video.setOnPreparedListener(mp->{if(!active(token,viewer)||player!=video){try{video.stopPlayback();}catch(Exception ignored){}return;}spinner.setVisibility(View.GONE);mp.setLooping(!storyMode&&!postMode);if(storyMode)recordView(item,viewer);video.start();
                if(musicControl!=null){musicClip[0]=Math.max(1,Math.min(NativeMusicMetadata.MAX_STORY_CLIP,video.getDuration()));videoPosition[0]=new NativeMusicPlayer.Position(){public boolean playing(){return active(token,viewer)&&player==video&&video.isPlaying();}public int positionMs(){return video.getCurrentPosition();}};musicReady[0]=true;musicControl.setEnabled(true);startMusic.run();}
            });
            video.setOnCompletionListener(mp->{if(active(token,viewer)&&player==video&&storyMode)storyPlayer.stop();});
            video.setOnErrorListener((mp,what,extra)->{if(active(token,viewer)&&player==video){spinner.setVisibility(View.GONE);mediaProblem(frame,"This video couldn't be played on this device.",()->showItem(index));}return true;});
            try{video.setVideoURI(Uri.parse(playbackUrl));}catch(Exception ex){spinner.setVisibility(View.GONE);mediaProblem(frame,"This video couldn't be opened.",()->showItem(index));}
        }
        if(storyMode&&item.hasOverlays){StoryOverlay layer=new StoryOverlay(activity,item);frame.addView(layer,new FrameLayout.LayoutParams(-1,-1));layer.setClickable(false);}
        gap(content,9);
        if(storyMode){
            if(musicControl!=null){add(content,musicControl);gap(content,5);add(content,label(soundtrack.track.artist,12,secondary,false));gap(content,9);}
            else if(item.row.optJSONObject("sticker_data")!=null&&item.row.optJSONObject("sticker_data").has("music")){add(content,label("Music unavailable in this version.",12,secondary,false));gap(content,7);}
            if(item.hasUnsupportedEffects)add(content,label("Web editing effects may differ in the native preview.",12,secondary,false));
            if(!item.caption.isEmpty()&&!item.hasOverlays){TextView caption=label(item.caption,15,text,false);caption.setTextIsSelectable(true);add(content,caption);}
            LinearLayout reacts=row();for(String emoji:new String[]{"❤️","😂","🔥","👏"}){TextView b=button(emoji,false,()->{});b.setEnabled(false);reacts.addView(b,new LinearLayout.LayoutParams(0,dp(44),1));hgap(reacts,4);}add(content,reacts);configureStoryReactions(reacts,item,token,viewer);
        }else{
            if(!item.caption.isEmpty()){TextView caption=label(item.caption,15,text,false);caption.setTextIsSelectable(true);add(content,caption);gap(content,8);}
            LinearLayout actions=row();TextView like=button("♡ "+item.likes,false,()->{});like.setEnabled(false);actions.addView(like,new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,8);TextView comments=label(item.comments+" comments",13,secondary,false);actions.addView(comments,new LinearLayout.LayoutParams(0,-2,1));hgap(actions,6);TextView save=button("Save",false,()->{});save.setEnabled(false);actions.addView(save,new LinearLayout.LayoutParams(0,dp(44),1));add(content,actions);configureSaved(save,item,token,viewer);
            configureLike(like,item,token,viewer);
        }
        gap(content,14);LinearLayout controls=row();TextView previous=button("‹ Previous",false,()->showItem(index-1)),next=button("Next ›",true,()->showItem(index+1));previous.setEnabled(index>0);next.setEnabled(index+1<items.size());
        controls.addView(previous,new LinearLayout.LayoutParams(0,dp(46),1));hgap(controls,8);controls.addView(next,new LinearLayout.LayoutParams(0,dp(46),1));add(content,controls);gap(content,8);add(content,button("Browse "+(postMode?"attachments":storyMode?"stories":"reels"),false,this::showList));
    }
    private void mediaProblem(FrameLayout frame,String detail,Runnable retry){
        stopPlayer();frame.removeAllViews();LinearLayout err=column();err.setGravity(Gravity.CENTER);err.setPadding(dp(12),dp(16),dp(12),dp(16));
        TextView msg=label(detail,14,0xfff0eff0,false);msg.setGravity(Gravity.CENTER);add(err,msg);gap(err,12);add(err,button("Retry",true,retry));frame.addView(err,new FrameLayout.LayoutParams(-1,-1));
    }
    private void stopPlayer(){
        storyPlayer.stop();
        if(controller!=null){try{controller.hide();}catch(Exception ignored){}controller=null;}
        VideoView old=player;player=null;if(old!=null){try{old.setOnPreparedListener(null);old.setOnErrorListener(null);old.setOnCompletionListener(null);old.stopPlayback();}catch(Exception ignored){}}
    }

    interface ImageResult{void finish(boolean success);}
    private void loadImage(ImageView target,String url,int token,String viewer,ImageResult result){
        try{images.execute(()->{
            if(closed||token!=generation||viewer==null||!viewer.equals(api.userId()))return;
            Bitmap bitmap=null;
            try{
                HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(10000);connection.setReadTimeout(15000);
                try{
                    if(connection.getResponseCode()!=200)throw new IOException("Media unavailable");
                    try(InputStream stream=connection.getInputStream()){byte[] bytes=readBounded(stream,MAX_IMAGE_DOWNLOAD);bitmap=decode(bytes,1600);}
                }finally{connection.disconnect();}
            }catch(Exception|OutOfMemoryError ignored){}
            Bitmap decoded=bitmap;activity.runOnUiThread(()->{
                if(!active(token,viewer)){if(decoded!=null)decoded.recycle();return;}
                if(decoded!=null)target.setImageBitmap(decoded);if(result!=null)result.finish(decoded!=null);
            });
        });}catch(RejectedExecutionException ignored){}
    }
    private void recordView(MediaItem item,String viewer){
        if(!storyMode||!recordedViews.add(item.id))return;
        try{io.execute(()->{try{if(viewer.equals(api.userId()))recordStoryView(api,item.id,viewer);}catch(Exception ignored){activity.runOnUiThread(()->{if(viewer.equals(sessionUser))recordedViews.remove(item.id);});}});}catch(RejectedExecutionException ignored){}
    }
    private void configureLike(TextView btn,MediaItem item,int token,String viewer){
        try{io.execute(()->{
            try{boolean liked=api.list("post_reactions","select","id","post_id","eq."+item.id,"user_id","eq."+SupabaseApi.uuid(viewer),"limit","1").length()>0;
                activity.runOnUiThread(()->{if(!active(token,viewer))return;btn.setText((liked?"♥ ":"♡ ")+item.likes);btn.setEnabled(true);
                    btn.setOnClickListener(v->{btn.setEnabled(false);try{io.execute(()->{try{if(!viewer.equals(api.userId()))return;boolean now=api.toggleLike(item.id);activity.runOnUiThread(()->{if(active(token,viewer)){item.likes=Math.max(0,item.likes+(now?1:-1));btn.setText((now?"♥ ":"♡ ")+item.likes);btn.setEnabled(true);}});}catch(Exception e){activity.runOnUiThread(()->{if(active(token,viewer)){btn.setEnabled(true);message("Couldn't update like. Try again.");}});}});}catch(RejectedExecutionException ignored){}});
                });
            }catch(Exception ignored){activity.runOnUiThread(()->{if(active(token,viewer)){btn.setText(item.likes+" likes");btn.setEnabled(false);}});}
        });}catch(RejectedExecutionException ignored){}
    }

    private void configureSaved(TextView button,MediaItem item,int token,String viewer){
        try{io.execute(()->{try{boolean saved=NativeContentApi.saved(api,viewer,item.id);activity.runOnUiThread(()->{if(active(token,viewer)){button.setText(saved?"Saved":"Save");button.setEnabled(true);button.setOnClickListener(v->{button.setEnabled(false);try{io.execute(()->{try{boolean next=NativeContentApi.toggleSaved(api,viewer,item.id);activity.runOnUiThread(()->{if(active(token,viewer)){button.setText(next?"Saved":"Save");button.setEnabled(true);}});}catch(Exception ex){activity.runOnUiThread(()->{if(active(token,viewer)){button.setEnabled(true);message("Couldn't update saved post");}});}});}catch(RejectedExecutionException ignored){}});}});}catch(Exception ex){activity.runOnUiThread(()->{if(active(token,viewer))button.setText("Save unavailable");});}});}catch(RejectedExecutionException ignored){}
    }
    private void configureStoryReactions(LinearLayout react,MediaItem item,int token,String viewer){
        final String[] emojis={"❤️","😂","🔥","👏"};
        try{io.execute(()->{try{String current=NativeContentApi.storyReaction(api,viewer,item.id);activity.runOnUiThread(()->{if(active(token,viewer)){for(int i=0;i<emojis.length;i++){final String emoji=emojis[i];TextView b=(TextView)react.getChildAt(i*2);b.setText(emoji+(emoji.equals(current)?" ✓":""));b.setEnabled(true);b.setOnClickListener(v->{for(int k=0;k<emojis.length;k++)react.getChildAt(k*2).setEnabled(false);try{io.execute(()->{try{String next=NativeContentApi.reactStory(api,viewer,item.id,emoji);activity.runOnUiThread(()->{if(active(token,viewer)){for(int k=0;k<emojis.length;k++){TextView x=(TextView)react.getChildAt(k*2);x.setText(emojis[k]+(emojis[k].equals(next)?" ✓":""));x.setEnabled(true);}}});}catch(Exception ex){activity.runOnUiThread(()->{if(active(token,viewer)){for(int k=0;k<emojis.length;k++)react.getChildAt(k*2).setEnabled(true);message("Couldn't update reaction");}});}});}catch(RejectedExecutionException ignored){}});}}});}catch(Exception ignored){}});}catch(RejectedExecutionException ignored){}
    }

    private void pickPhoto(){
        if(dialog==null||publishing||!api.signedIn())return;
        pickerUser=sessionUser;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("image/*");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{activity.startActivityForResult(intent,PHOTO_REQUEST);}catch(Exception e){pickerUser=null;message("Photo selection isn't available on this device.");}
    }
    /** Route from the host's onActivityResult, before its existing photo handling. */
    boolean handleActivityResult(int requestCode,int resultCode,Intent data){
        if(creator.handleActivityResult(requestCode,resultCode,data))return true;
        if(requestCode!=PHOTO_REQUEST)return false;
        String viewer=pickerUser;pickerUser=null;
        if(resultCode!=Activity.RESULT_OK||data==null||data.getData()==null||dialog==null||viewer==null||!viewer.equals(api.userId())||!viewer.equals(sessionUser))return true;
        final Uri uri=data.getData();if(!"content".equals(uri.getScheme())){message("Choose a photo from your device's photo picker.");return true;}
        int token=++generation;toolbar("Public story",this::showList,false);loading("Opening photo…");
        try{images.execute(()->{
            try{
                ContentResolver resolver=activity.getContentResolver();byte[] bytes;
                try(InputStream stream=resolver.openInputStream(uri)){if(stream==null)throw new IOException("Photo couldn't be opened");bytes=readBounded(stream,MAX_PHOTO);}
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                String mime=opts.outMimeType;if(!validPhotoMime(mime)||opts.outWidth<=0||opts.outHeight<=0)throw new IOException("Choose a JPEG, PNG, WebP or GIF image.");
                Bitmap bmp=decode(bytes,1500);if(bmp==null)throw new IOException("Photo couldn't be opened");
                activity.runOnUiThread(()->{if(active(token,viewer))showPhotoPreview(bytes,mime,bmp);else bmp.recycle();});
            }catch(Exception|OutOfMemoryError ex){activity.runOnUiThread(()->{if(active(token,viewer))fail("Couldn't open photo",safeError(ex),this::showList);});}
        });}catch(RejectedExecutionException ignored){}
        return true;
    }
    private void showPhotoPreview(byte[] data,String mime,Bitmap bitmap){
        int token=++generation;String viewer=sessionUser;toolbar("Public story",this::showList,false);
        LinearLayout content=scrollContent();ImageView preview=new ImageView(activity);preview.setImageBitmap(bitmap);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setBackground(shape(0xff101014,16,0));preview.setClipToOutline(true);
        content.addView(preview,new LinearLayout.LayoutParams(-1,dp(340)));gap(content,13);add(content,label("Share as a public story",19,text,true));gap(content,6);add(content,label("The photo will be visible to your public story audience for 24 hours. Close Friends sharing and story editing are not included in this Android preview.",13,secondary,false));gap(content,15);
        TextView publish=button("Share public story",true,()->{if(publishing)return;publishing=true;if(dialog!=null){dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false);}if(toolbar!=null)for(int n=0;n<toolbar.getChildCount();n++)toolbar.getChildAt(n).setEnabled(false);loading("Sharing story…");try{io.execute(()->{
            try{
                if(!viewer.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign in again");
                createPublicPhotoStory(api,data,mime);
                activity.runOnUiThread(()->{publishing=false;if(active(token,viewer)){dialog.setCancelable(true);message("Story shared!");load(true);}});
            }catch(Exception ex){activity.runOnUiThread(()->{publishing=false;if(active(token,viewer)){dialog.setCancelable(true);message(safeError(ex));showPhotoPreview(data,mime,bitmap);}});}
        });}catch(RejectedExecutionException ignored){publishing=false;if(dialog!=null)dialog.setCancelable(true);showPhotoPreview(data,mime,bitmap);}});add(content,publish);gap(content,8);add(content,button("Choose another photo",false,this::pickPhoto));
    }

    // Data and authorization helpers separated from UI code so they can be tested on the JVM.
    static final class MediaItem{
        final String id,owner,name,url,kind,caption,date,expires,visibility;final JSONObject row;final boolean restricted;
        final boolean hasOverlays,hasUnsupportedEffects;int likes;final int comments;
        MediaItem(JSONObject j,String owner,String url,String kind,boolean story){
            row=j;id=j.optString("id");this.owner=owner;this.url=url;this.kind=kind;visibility=NativeContentApi.normalizeVisibility(string(j,"visibility"));restricted=NativeContentApi.CLOSE.equals(visibility);
            JSONObject profile=j.optJSONObject("profiles");String display=string(profile,"display_name");if(display.isEmpty())display=string(profile,"username");name=display.isEmpty()?"Prangon member":display;
            caption=string(j,story?"text_overlay":"caption");String stamp=string(j,"created_at");date=stamp.length()>=10?stamp.substring(0,10):"";
            expires=string(j,"expires_at");likes=j.optInt("likes_count",0);comments=j.optInt("comments_count",0);
            JSONObject style=j.optJSONObject("text_style"),stickers=j.optJSONObject("sticker_data");
            hasOverlays=story&&(array(style,"texts").length()>0||array(style,"drawings").length()>0||array(stickers,"stickers").length()>0);
            String filter=string(j,"filter_name");hasUnsupportedEffects=story&&(!filter.isEmpty()&&!"none".equals(filter)||hasOverlays);
        }
        boolean expired(){return parseTime(expires)<=System.currentTimeMillis();}
    }
    static List<MediaItem> fetchStories(SupabaseApi api)throws Exception{
        JSONArray rows=new JSONArray();for(JSONObject row:NativeContentApi.listRows(api,"story"))rows.put(row);return filterStories(rows,System.currentTimeMillis());
    }
    static List<MediaItem> fetchReels(SupabaseApi api)throws Exception{
        JSONArray rows=new JSONArray();for(JSONObject row:NativeContentApi.listRows(api,"reel"))rows.put(row);return filterReels(rows);
    }
    static List<MediaItem> filterStories(JSONArray rows,long now){
        ArrayList<MediaItem> out=new ArrayList<>();
        for(int i=0;i<rows.length()&&out.size()<STORY_LIMIT;i++){
            JSONObject r=rows.optJSONObject(i);if(r==null)continue;
            String owner=string(r,"user_id"),kind=string(r,"media_type"),url=string(r,"media_url"),id=string(r,"id");
            if(!isUuid(owner)||!isUuid(id)||!r.has("is_archived")||r.optBoolean("is_archived",true)||parseTime(string(r,"expires_at"))<=now)continue;
            if(!("image".equals(kind)||"video".equals(kind))||!NativeContentApi.mediaAllowed(url,string(r,"visibility"),owner,"story",id))continue;
            out.add(new MediaItem(r,owner,url,kind,true));
        }return out;
    }
    static List<MediaItem> filterReels(JSONArray rows){
        ArrayList<MediaItem> out=new ArrayList<>();
        for(int i=0;i<rows.length()&&out.size()<REEL_LIMIT;i++){
            JSONObject r=rows.optJSONObject(i);if(r==null)continue;
            String owner=string(r,"user_id"),id=string(r,"id");
            if(!isUuid(owner)||!isUuid(id)||NativeContentApi.normalizeVisibility(string(r,"visibility")).isEmpty()||!r.optBoolean("is_reel",false)||!r.has("is_archived")||r.optBoolean("is_archived",true)||!r.has("circle_id")||!r.isNull("circle_id"))continue;
            for(JSONObject media:NativeContentApi.postAssets(r))if("video".equals(string(media,"media_type"))){out.add(new MediaItem(r,owner,string(media,"media_url"),"video",false));break;}
        }return out;
    }
    static boolean isPublicVisibility(String s){return "public".equals(s)||"\\x7075626c6963".equalsIgnoreCase(s);}
    static boolean isUuid(String s){try{SupabaseApi.uuid(s);return true;}catch(Exception ignored){return false;}}
    static boolean allowedPublicMedia(String url,String bucket,String owner){
        if(!isUuid(owner)||!("stories".equals(bucket)||"post-media".equals(bucket)))return false;
        try{
            URI uri=new URI(url),base=new URI(SupabaseApi.BASE);
            if(!"https".equals(uri.getScheme())||!base.getHost().equals(uri.getHost())||uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||uri.getRawQuery()!=null||uri.getRawFragment()!=null)return false;
            String raw=uri.getRawPath(),prefix="/storage/v1/object/public/"+bucket+"/"+owner+"/";
            if(raw==null||!raw.startsWith(prefix)||raw.contains("%")||raw.contains("\\"))return false;
            String relative=raw.substring(prefix.length());if(relative.isEmpty()||!relative.matches("[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)*"))return false;
            for(String part:relative.split("/"))if(".".equals(part)||"..".equals(part))return false;
            return true;
        }catch(Exception ignored){return false;}
    }
    static long parseTime(String raw){
        if(raw==null||raw.isEmpty())return 0L;
        try{
            String normalized=raw.replaceFirst(" ","T").replaceFirst("\\.[0-9]+(?=Z|[+-]|$)","");
            if(normalized.endsWith("Z"))normalized=normalized.substring(0,normalized.length()-1)+"+0000";
            normalized=normalized.replaceFirst("([+-][0-9]{2}):([0-9]{2})$","$1$2");if(normalized.matches(".*[+-][0-9]{2}$"))normalized+="00";
            SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);fmt.setLenient(false);Date dt=fmt.parse(normalized);return dt==null?0L:dt.getTime();
        }catch(Exception ignored){return 0L;}
    }
    static String isoNow(){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date());}
    static String string(JSONObject j,String key){return j==null||j.isNull(key)?"":j.optString(key,"");}
    static JSONArray array(JSONObject j,String key){JSONArray a=j==null?null:j.optJSONArray(key);return a!=null?a:new JSONArray();}
    static boolean validPhotoMime(String mime){return Arrays.asList("image/jpeg","image/png","image/webp","image/gif").contains(mime);}
    static byte[] readBounded(InputStream in,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
        while((n=in.read(buf))!=-1){if(n==0)continue;if(out.size()+n>limit)throw new IOException("Media exceeds the native preview size limit.");out.write(buf,0,n);}return out.toByteArray();
    }
    static JSONObject createPublicPhotoStory(SupabaseApi api,byte[] photo,String mime)throws Exception{
        if(photo==null||photo.length==0||photo.length>MAX_PHOTO||!validPhotoMime(mime))throw new IllegalArgumentException("Choose a supported photo up to 20 MB");
        api.ensureCanPost();String viewer=SupabaseApi.uuid(api.userId()),story=UUID.randomUUID().toString();
        String path=viewer+"/"+UUID.randomUUID()+"."+mime.substring(6).replace("jpeg","jpg");
        String url=SupabaseApi.BASE+"/storage/v1/object/public/stories/"+path;
        try{api.auth("POST","/storage/v1/object/stories/"+path,photo,mime,null);}catch(Exception uploadError){try{removeStoryPhoto(api,path,viewer);}catch(Exception ignored){}throw uploadError;}
        try{
            return api.insert("stories",SupabaseApi.json("id",story,"user_id",viewer,"media_url",url,"media_type","image","visibility","public"));
        }catch(Exception insertError){
            // A lost response may hide a successful insert. Confirm before removing public bytes.
            JSONArray found;
            try{found=api.list("stories","select","id,user_id,media_url","id","eq."+story,"user_id","eq."+viewer,"limit","1");}
            catch(Exception uncertain){throw new SupabaseApi.ApiError(500,"Could not confirm story. Check Stories before retrying.");}
            if(found.length()>0){JSONObject saved=found.getJSONObject(0);if(story.equals(string(saved,"id"))&&viewer.equals(string(saved,"user_id"))&&url.equals(string(saved,"media_url")))return saved;throw new SupabaseApi.ApiError(500,"Could not confirm story. Check Stories before retrying.");}
            try{removeStoryPhoto(api,path,viewer);}catch(Exception ignored){}throw insertError;
        }
    }
    private static void removeStoryPhoto(SupabaseApi api,String path,String viewer)throws Exception{
        if(!viewer.equals(api.userId())||!path.startsWith(viewer+"/"))return;
        JSONObject payload=SupabaseApi.json("prefixes",new JSONArray().put(path));
        api.auth("DELETE","/storage/v1/object/stories",payload.toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
    }
    static void recordStoryView(SupabaseApi api,String story,String viewer)throws Exception{
        if(!SupabaseApi.uuid(viewer).equals(api.userId()))return;
        JSONObject payload=SupabaseApi.json("story_id",SupabaseApi.uuid(story),"viewer_id",viewer);
        api.auth("POST","/rest/v1/story_views?on_conflict=story_id%2Cviewer_id",payload.toString().getBytes(StandardCharsets.UTF_8),"application/json","resolution=ignore-duplicates,return=minimal");
        JSONObject rpc=SupabaseApi.json("p_story_id",story);
        api.auth("POST","/rest/v1/rpc/increment_story_views",rpc.toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
    }
    private static Bitmap decode(byte[] bytes,int max){
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        if(opts.outWidth<=0||opts.outHeight<=0)return null;int sample=1;while((long)Math.max(opts.outWidth,opts.outHeight)/sample>max&&sample<32768)sample*=2;opts.inJustDecodeBounds=false;opts.inSampleSize=sample;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
    }
    private static String safeError(Throwable e){String s=e.getMessage();if(e instanceof SupabaseApi.ApiError&&((SupabaseApi.ApiError)e).status==401)return "Please sign in again.";if(s==null||s.isEmpty())return "Check your connection and try again.";return s.length()>160?s.substring(0,160):s;}

    // Draw only actual saved overlays. No fabricated sticker responses or filter simulation.
    private static final class StoryOverlay extends View{
        private final MediaItem item;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        StoryOverlay(Activity activity,MediaItem item){super(activity);this.item=item;setWillNotDraw(false);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        private float coord(JSONObject j,String axis,float max){return (float)(Math.max(0,Math.min(100,j.optDouble(axis,50)))/100d*max);}
        private int color(String value,int fallback){try{return Color.parseColor(value);}catch(Exception ignored){return fallback;}}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
            JSONObject style=item.row.optJSONObject("text_style");JSONArray paths=array(style,"drawings");
            for(int i=0;i<Math.min(paths.length(),100);i++){
                JSONObject drawing=paths.optJSONObject(i);if(drawing==null)continue;JSONArray points=array(drawing,"points");Path path=new Path();boolean started=false;
                for(int n=0;n<Math.min(points.length(),3000);n++){JSONObject p=points.optJSONObject(n);if(p==null)continue;float x=coord(p,"x",w),y=coord(p,"y",h);if(!started){path.moveTo(x,y);started=true;}else path.lineTo(x,y);}
                if(started){paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth((float)Math.max(1,Math.min(20,drawing.optDouble("width",4)))*w/1000f);paint.setColor(color(string(drawing,"color"),Color.WHITE));canvas.drawPath(path,paint);}
            }
            paint.setStyle(Paint.Style.FILL);
            JSONArray texts=array(style,"texts");
            for(int i=0;i<Math.min(texts.length(),60);i++){JSONObject t=texts.optJSONObject(i);if(t==null)continue;String value=string(t,"text");if(value.isEmpty())continue;float size=(float)Math.max(12,Math.min(48,t.optDouble("fontSize",24)))*w/360f;paint.setTextSize(size);int face=t.optBoolean("bold")?Typeface.BOLD:Typeface.NORMAL;if(t.optBoolean("italic"))face|=Typeface.ITALIC;String font=string(t,"fontStyle");paint.setTypeface(Typeface.create("serif".equals(font)?"serif":"mono".equals(font)?"monospace":"handwritten".equals(font)?"cursive":"sans-serif",face));paint.setTextAlign(Paint.Align.CENTER);paint.setColor(color(string(t,"color"),Color.WHITE));float x=coord(t,"x",w),y=coord(t,"y",h);String[] lines=value.substring(0,Math.min(value.length(),500)).split("\n",12);float lineHeight=size*1.2f,startY=y-(lines.length-1)*lineHeight/2;
                for(int n=0;n<lines.length;n++){String line=lines[n];if(line.length()>75)line=line.substring(0,75);float width=Math.min(w*.9f,paint.measureText(line));if(!string(t,"bgColor").isEmpty()){int fill=paint.getColor();paint.setColor(0xaa000000);canvas.drawRoundRect(x-width/2-4,startY+n*lineHeight-size,x+width/2+4,startY+n*lineHeight+size*.25f,5,5,paint);paint.setColor(fill);}paint.setShadowLayer(1.4f,0,1,Color.BLACK);canvas.drawText(line,x,startY+n*lineHeight-size*(paint.ascent()+paint.descent())/(2*size),paint);paint.clearShadowLayer();}
            }
            JSONArray stickers=array(item.row.optJSONObject("sticker_data"),"stickers");
            for(int i=0;i<Math.min(stickers.length(),60);i++){JSONObject s=stickers.optJSONObject(i);if(s==null)continue;JSONObject data=s.optJSONObject("data");String type=string(s,"type");float x=coord(s,"x",w),y=coord(s,"y",h);
                if("emoji".equals(type)){String emoji=string(data,"emoji");paint.setTypeface(Typeface.DEFAULT);paint.setTextSize(45*w/360f);paint.setColor(Color.WHITE);paint.setTextAlign(Paint.Align.CENTER);canvas.drawText(emoji,x,y-(paint.ascent()+paint.descent())/2,paint);}
                else if("poll".equals(type)||"question".equals(type)||"countdown".equals(type)){
                    String title="countdown".equals(type)?string(data,"label"):string(data,"question");if(title.isEmpty())continue;float width=Math.min(w*.75f,220*w/360f),height=56*w/360f;
                    paint.setColor(0xfff4f4f5);canvas.drawRoundRect(x-width/2,y-height/2,x+width/2,y+height/2,12,12,paint);
                    paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(Math.max(9,13*w/360f));paint.setTextAlign(Paint.Align.CENTER);paint.setColor(0xff26272a);canvas.drawText(title.length()>32?title.substring(0,32)+"…":title,x,y+paint.getTextSize()*.3f,paint);
                }
            }
        }
    }

    private int dp(float n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private GradientDrawable shape(int color,int radius,int line){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(line!=0)d.setStroke(dp(1),line);return d;}
    private TextView label(String value,float size,int color,boolean bold){TextView t=new TextView(activity);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setLineSpacing(dp(2),1);return t;}
    private TextView button(String name,boolean primary,Runnable action){TextView v=label(name,14,primary?Color.WHITE:accent,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(44));v.setPadding(dp(11),dp(8),dp(11),dp(8));v.setBackground(new RippleDrawable(ColorStateList.valueOf(dark?0x33ffffff:0x20ff4f5a),shape(primary?accent:accentSoft,13,0),null));v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->action.run());return v;}
    private void add(LinearLayout to,View v){to.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void gap(LinearLayout to,int n){to.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(n)));}
    private void hgap(LinearLayout to,int n){to.addView(new View(activity),new LinearLayout.LayoutParams(dp(n),1));}
    private void message(String s){Toast.makeText(activity,s,Toast.LENGTH_LONG).show();}
}
