package app.prangon.android;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Native post/story/reel composer. Local drafts live only in the app cache. */
final class NativeCreator {
 static final int PICK_REQUEST=91;
 private final Activity activity;private final SupabaseApi api;private final ExecutorService io;
 private final ExecutorService work=Executors.newSingleThreadExecutor();
 private final int bg,card,text,muted,soft,border,accent=0xffed3e53,accentSoft;
 private Dialog dialog;private LinearLayout root,header,body;private VideoView player;private MediaController controls;
 private final NativeMusicCatalog musicCatalog;private final NativeMusicPicker musicPicker;private NativeMusicCatalog.Selection storyMusic;
 private Runnable onShared;
 void setOnShared(Runnable r){onShared=r;}
 private File draftDir;private String viewer,mode="post",audience=NativeContentApi.PUBLIC,caption="";
 private int selected,generation;private boolean busy,closed,pickerPending;
 private final ArrayList<Draft> drafts=new ArrayList<>();
 private static final class Draft {
   File source,working;String mime;long duration;NativePhotoEditor.Edit edit=new NativePhotoEditor.Edit();
   Draft(File f,String m,long d){source=f;working=f;mime=m;duration=d;}
   boolean video(){return mime.startsWith("video/");}
 }
 NativeCreator(Activity a,SupabaseApi api,ExecutorService io){
   activity=a;this.api=api;this.io=io;musicCatalog=new NativeMusicCatalog(a);musicPicker=new NativeMusicPicker(a,musicCatalog);boolean dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
   bg=dark?0xff121216:0xfff7f6f5;card=dark?0xff202024:0xffffffff;text=dark?0xfff2f1f1:0xff252226;muted=dark?0xffa5a3ae:0xff756e75;soft=dark?0xff29272d:0xfff0eded;border=dark?0xff343239:0xffe8e3e2;accentSoft=dark?0xff42242d:0xffffe7ea;
 }
 void show(String type){
   if(closed||activity.isFinishing()||!api.signedIn())return;clear();
   viewer=api.userId();mode=Arrays.asList("story","reel","post").contains(type)?type:"post";audience=NativeContentApi.PUBLIC;caption="";selected=0;
   draftDir=new File(activity.getCacheDir(),"native-creator-"+UUID.randomUUID());if(!draftDir.mkdirs()){message("Couldn't prepare a media draft.");return;}
   dialog=new Dialog(activity,android.R.style.Theme_Material_NoActionBar);root=column();root.setBackgroundColor(bg);header=row();header.setPadding(dp(14),dp(8),dp(14),dp(8));root.addView(header,new LinearLayout.LayoutParams(-1,-2));body=column();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));dialog.setContentView(root);
   dialog.setOnDismissListener(d->{if(dialog==d){dialog=null;generation++;stop();disposeDraft();}});
   dialog.show();Window win=dialog.getWindow();if(win!=null){
    win.setLayout(-1,-1);win.setStatusBarColor(bg);win.setNavigationBarColor(bg);win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    if(Build.VERSION.SDK_INT>=30){win.setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,i)->{Insets safe=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());Insets ime=i.getInsets(WindowInsets.Type.ime());v.setPadding(safe.left,safe.top,safe.right,Math.max(safe.bottom,ime.bottom));return WindowInsets.CONSUMED;});root.requestApplyInsets();}
   }
   render();
 }
 void pause(){musicPicker.pause();if(player!=null)try{player.pause();}catch(Exception ignored){}}
 void clear(){generation++;musicPicker.clear();stop();Dialog old=dialog;dialog=null;if(old!=null)try{old.dismiss();}catch(Exception ignored){}disposeDraft();}
 void close(){closed=true;clear();work.shutdownNow();}
 private void disposeDraft(){musicPicker.clear();storyMusic=null;pickerPending=false;busy=false;viewer=null;drafts.clear();caption="";selected=0;File dir=draftDir;draftDir=null;if(dir!=null)deleteTree(dir);}
 private static void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File child:children)deleteTree(child);f.delete();}
 private boolean active(int token,String owner){return !closed&&dialog!=null&&dialog.isShowing()&&generation==token&&owner!=null&&owner.equals(viewer)&&owner.equals(api.userId());}
 private void stop(){if(controls!=null){try{controls.hide();}catch(Exception ignored){}controls=null;}VideoView p=player;player=null;if(p!=null)try{p.setOnPreparedListener(null);p.stopPlayback();}catch(Exception ignored){}}
 private String title(){return "story".equals(mode)?"New story":"reel".equals(mode)?"New reel":"New post";}
 private void render(){
   if(dialog==null)return;if(!busy)dialog.setCancelable(true);final int token=++generation;stop();header.removeAllViews();body.removeAllViews();
   boolean story="story".equals(mode);setChrome(story);if(story){renderStory(token);return;}
   header.addView(button("Cancel",false,this::clear),new LinearLayout.LayoutParams(-2,dp(44)));TextView heading=label(title(),20,text,true);heading.setGravity(Gravity.CENTER);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));TextView share=button("Share",true,this::publish);share.setEnabled(!busy);header.addView(share,new LinearLayout.LayoutParams(-2,dp(44)));
   ScrollView scroll=new ScrollView(activity);LinearLayout list=column();list.setPadding(dp(15),dp(8),dp(15),dp(25));scroll.addView(list,new ScrollView.LayoutParams(-1,-2));body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
   LinearLayout format=column();format.setPadding(0,dp(4),0,dp(10));add(list,format);LinearLayout segment=row();for(String type:new String[]{"post","story","reel"}){TextView option=choice(type.substring(0,1).toUpperCase(Locale.US)+type.substring(1),type.equals(mode),()->chooseMode(type));segment.addView(option,new LinearLayout.LayoutParams(0,dp(44),1));if(!"reel".equals(type))hgap(segment,5);}add(format,segment);
   LinearLayout audienceCard=column();audienceCard.setPadding(dp(4),dp(5),dp(4),dp(10));add(list,audienceCard);add(audienceCard,label("Audience",14,text,true));gap(audienceCard,9);LinearLayout audienceRow=row();
   TextView pub=choice("Public",NativeContentApi.PUBLIC.equals(audience),()->{audience=NativeContentApi.PUBLIC;render();});TextView close=choice("★ Close Friends",NativeContentApi.CLOSE.equals(audience),()->{audience=NativeContentApi.CLOSE;render();});
   audienceRow.addView(pub,new LinearLayout.LayoutParams(0,dp(44),1));hgap(audienceRow,8);audienceRow.addView(close,new LinearLayout.LayoutParams(0,dp(44),1));add(audienceCard,audienceRow);gap(audienceCard,7);add(audienceCard,label(NativeContentApi.CLOSE.equals(audience)?"Only your Close Friends can access this media. Uses private storage.":"Your public audience can see this content.",12,muted,false));
   LinearLayout mediaCard=surface(list);LinearLayout mediaHeader=row();TextView mediaTitle=label("Media",16,text,true);mediaHeader.addView(mediaTitle,new LinearLayout.LayoutParams(0,-2,1));TextView count=label(drafts.size()+" / "+("post".equals(mode)?10:1),12,muted,true);mediaHeader.addView(count,new LinearLayout.LayoutParams(-2,-2));add(mediaCard,mediaHeader);gap(mediaCard,8);
   if(drafts.isEmpty()){LinearLayout drop=column();drop.setGravity(Gravity.CENTER);drop.setPadding(dp(18),dp(28),dp(18),dp(28));GradientDrawable line=shape(soft,20,0);line.setStroke(dp(2),border,dp(6),dp(5));drop.setBackground(line);TextView symbol=label("reel".equals(mode)?"▶":"↑",34,accent,true);symbol.setGravity(Gravity.CENTER);symbol.setBackground(shape(accentSoft,40,0));drop.addView(symbol,new LinearLayout.LayoutParams(dp(70),dp(70)));gap(drop,14);TextView dropHeading=label("reel".equals(mode)?"Choose a video":"Upload photos or videos",17,text,true);dropHeading.setGravity(Gravity.CENTER);add(drop,dropHeading);gap(drop,6);TextView details=label("post".equals(mode)?"Up to 10 files · 50 MB each":"One video · up to 50 MB",13,muted,false);details.setGravity(Gravity.CENTER);add(drop,details);gap(drop,12);drop.addView(button("Browse files",false,this::pick),new LinearLayout.LayoutParams(dp(140),dp(44)));drop.setClickable(true);drop.setOnClickListener(v->pick());add(mediaCard,drop);}
   else{
     if(selected>=drafts.size())selected=drafts.size()-1;Draft d=drafts.get(selected);
     HorizontalScrollView strip=new HorizontalScrollView(activity);strip.setHorizontalScrollBarEnabled(false);LinearLayout rail=row();
     for(int i=0;i<drafts.size();i++){final int index=i;Draft item=drafts.get(i);TextView b=choice((item.video()?"Video ":"Photo ")+(i+1),i==selected,()->{selected=index;render();});rail.addView(b,new LinearLayout.LayoutParams(dp(92),dp(44)));hgap(rail,6);}
     if("post".equals(mode)&&drafts.size()<10){rail.addView(button("+ Add",false,this::pick),new LinearLayout.LayoutParams(dp(75),dp(44)));}
     strip.addView(rail);add(mediaCard,strip);gap(mediaCard,9);
     FrameLayout frame=new FrameLayout(activity);frame.setBackground(shape(0xff101014,15,0));frame.setClipToOutline(true);mediaCard.addView(frame,new LinearLayout.LayoutParams(-1,dp(255)));
     if(d.video()){
       VideoView video=new VideoView(activity);player=video;frame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));MediaController ctl=new MediaController(activity);controls=ctl;ctl.setAnchorView(video);video.setMediaController(ctl);
       video.setOnPreparedListener(mp->{if(player!=video)return;video.seekTo(1);});video.setOnErrorListener((mp,w,e)->{if(player==video){frame.removeAllViews();TextView err=label("This video cannot be previewed on this device.",14,Color.WHITE,false);err.setGravity(Gravity.CENTER);frame.addView(err,new FrameLayout.LayoutParams(-1,-1));}return true;});
       try{video.setVideoURI(Uri.fromFile(d.working));}catch(Exception ignored){}
       TextView play=button("▶ Play preview",false,()->{if(player==video)video.start();});gap(mediaCard,8);add(mediaCard,play);gap(mediaCard,7);
       add(mediaCard,label(String.format(Locale.US,"%.1f seconds · %s",d.duration/1000.0,d.mime),12,muted,false));gap(mediaCard,7);
       add(mediaCard,button("Trim video (keyframe aligned)",false,()->trimDialog(d)));
       if("story".equals(mode)&&d.duration>30_000){gap(mediaCard,7);add(mediaCard,label("Trim to 30 seconds or less before sharing.",13,accent,true));}
       gap(mediaCard,6);add(mediaCard,label("Video crop, filters, text burn-in and re-encoding are not available in this native editor.",12,muted,false));
     }else{
       ImageView photo=new ImageView(activity);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);frame.addView(photo,new FrameLayout.LayoutParams(-1,-1));ProgressBar spinner=new ProgressBar(activity);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER);frame.addView(spinner,lp);
       NativePhotoEditor.Edit edit=d.edit.copy();String owner=viewer;try{work.execute(()->{try{Bitmap bm=NativePhotoEditor.preview(d.source,edit,1080);activity.runOnUiThread(()->{if(active(token,owner)){spinner.setVisibility(View.GONE);photo.setImageBitmap(bm);}else bm.recycle();});}catch(Exception|OutOfMemoryError ex){activity.runOnUiThread(()->{if(active(token,owner)){spinner.setVisibility(View.GONE);message("Couldn't preview photo");}});}});}catch(RejectedExecutionException ignored){}
       gap(mediaCard,8);LinearLayout first=row();first.addView(button("Rotate 90°",false,()->{d.edit.rotation=(d.edit.rotation+90)%360;render();}),new LinearLayout.LayoutParams(0,dp(44),1));hgap(first,6);first.addView(button("Crop: "+d.edit.crop,false,()->cropDialog(d)),new LinearLayout.LayoutParams(0,dp(44),1));add(mediaCard,first);gap(mediaCard,6);
       HorizontalScrollView filters=new HorizontalScrollView(activity);filters.setHorizontalScrollBarEnabled(false);LinearLayout frow=row();for(String f:new String[]{"Original","Warm","Cool","B&W","Vivid","Fade"}){frow.addView(choice(f,f.equals(d.edit.filter),()->{d.edit.filter=f;render();}),new LinearLayout.LayoutParams(dp(85),dp(44)));hgap(frow,5);}filters.addView(frow);add(mediaCard,filters);gap(mediaCard,6);
       LinearLayout editing=row();editing.addView(button(d.edit.text.isEmpty()?"Aa Text":"Edit text",false,()->textDialog(d)),new LinearLayout.LayoutParams(0,dp(44),1));hgap(editing,6);editing.addView(button(d.edit.emoji.isEmpty()?"◎ Sticker":"Sticker "+d.edit.emoji,false,()->emojiDialog(d)),new LinearLayout.LayoutParams(0,dp(44),1));hgap(editing,6);editing.addView(button("Reset",false,()->{d.edit=new NativePhotoEditor.Edit();render();}),new LinearLayout.LayoutParams(0,dp(44),1));add(mediaCard,editing);
     }
     gap(mediaCard,8);LinearLayout actions=row();
     if("post".equals(mode)){TextView earlier=button("‹ Earlier",false,()->{Collections.swap(drafts,selected,selected-1);selected--;render();});earlier.setEnabled(selected>0);actions.addView(earlier,new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,6);TextView later=button("Later ›",false,()->{Collections.swap(drafts,selected,selected+1);selected++;render();});later.setEnabled(selected+1<drafts.size());actions.addView(later,new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,6);}
     actions.addView(button("Remove",false,()->{Draft removed=drafts.remove(selected);removed.source.delete();if(!removed.working.equals(removed.source))removed.working.delete();selected=Math.max(0,Math.min(selected,drafts.size()-1));render();}),new LinearLayout.LayoutParams(0,dp(44),1));add(mediaCard,actions);
     if(!"post".equals(mode)){gap(mediaCard,5);add(mediaCard,button("Choose another file",false,this::pick));}
   }
   if("story".equals(mode)){
     LinearLayout music=surface(list);add(music,label("Music",16,text,true));gap(music,7);
     add(music,button(storyMusic==null?"Choose music from Prangon Originals":"♫ "+storyMusic.track.title+" · Edit clip",false,this::pickMusic));
     if(storyMusic!=null){gap(music,6);add(music,label(storyMusic.track.artist+" · "+Math.round(storyMusic.volume*100)+"% volume",12,muted,false));gap(music,5);add(music,button("Remove music",false,()->{storyMusic=null;render();}));}
   }
   LinearLayout captionCard=surface(list);add(captionCard,label("story".equals(mode)?"Story caption":"Caption",15,text,true));gap(captionCard,7);EditText input=new EditText(activity);input.setTextColor(text);input.setHintTextColor(muted);input.setTextSize(15);input.setHint("Write something…");input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);input.setMinLines(3);input.setMaxLines(6);input.setGravity(Gravity.TOP);input.setPadding(dp(12),dp(10),dp(12),dp(10));input.setBackground(shape(soft,12,border));input.setFilters(new InputFilter[]{new InputFilter.LengthFilter("story".equals(mode)?240:5000)});input.setText(caption);input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int c){caption=s.toString();}public void afterTextChanged(Editable e){}});add(captionCard,input);gap(captionCard,7);
   add(captionCard,label("story".equals(mode)?"Caption is displayed as a real saved text overlay. Story disappears after 24 hours.":"Media is shared in the order shown above.",12,muted,false));
   add(list,button("Share "+("story".equals(mode)?"story":"reel".equals(mode)?"reel":"post"),true,this::publish));
 }

 private static final int STORY_BG=0xff101116,STORY_PANEL=0xff202126,STORY_FG=0xfff9fafb,STORY_MUTED=0xffa3a6b2,STORY_ACCENT=0xffff4f63;
 private void setChrome(boolean story){if(root==null)return;root.setBackgroundColor(story?STORY_BG:bg);header.setBackgroundColor(story?STORY_BG:bg);body.setBackgroundColor(story?STORY_BG:bg);Window w=dialog.getWindow();if(w!=null){w.setStatusBarColor(story?STORY_BG:bg);w.setNavigationBarColor(story?STORY_BG:bg);if(Build.VERSION.SDK_INT>=30&&w.getInsetsController()!=null){int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;w.getInsetsController().setSystemBarsAppearance(story||text==0xfff2f1f1?0:mask,mask);}}}
 private TextView storyButton(String value,boolean main,Runnable click){TextView v=label(value,13,STORY_FG,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(44));v.setPadding(dp(9),dp(6),dp(9),dp(6));v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),shape(main?STORY_ACCENT:0xff24252d,24,main?0:0xff45464e),null));v.setOnClickListener(x->click.run());v.setFocusable(true);return v;}
 private TextView storyText(String value,float size,int color,boolean bold){TextView v=label(value,size,color,bold);v.setGravity(Gravity.CENTER);return v;}
 private LinearLayout storyTabs(){LinearLayout tabs=row();for(String t:new String[]{"post","story","reel"}){TextView v=storyButton(t.substring(0,1).toUpperCase(Locale.US)+t.substring(1),mode.equals(t),()->chooseMode(t));tabs.addView(v,new LinearLayout.LayoutParams(0,dp(44),1));if(!"reel".equals(t))hgap(tabs,6);}return tabs;}
 private void audiencePicker(){new AlertDialog.Builder(activity).setTitle("Share with").setSingleChoiceItems(new String[]{"Public","Close Friends"},NativeContentApi.CLOSE.equals(audience)?1:0,(d,n)->{audience=n==1?NativeContentApi.CLOSE:NativeContentApi.PUBLIC;d.dismiss();render();}).setNegativeButton("Cancel",null).show();}
 private void captionSheet(){EditText field=new EditText(activity);field.setHint("Write a caption");field.setText(caption);field.setMinLines(2);field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});new AlertDialog.Builder(activity).setTitle("Story caption").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Apply",(d,w)->{caption=field.getText().toString();render();}).show();}
 private void renderStory(int token){
   TextView close=storyButton("×",false,this::clear);close.setTextSize(25);close.setContentDescription("Close story composer");header.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));LinearLayout titles=column();add(titles,storyText("New story",16,STORY_FG,true));gap(titles,3);add(titles,storyText(drafts.isEmpty()?"Share a moment":"Edit your story",11,STORY_MUTED,false));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));TextView help=storyButton("?",false,()->message("Stories disappear after 24 hours. Choose a photo or video, then share."));header.addView(help,new LinearLayout.LayoutParams(dp(44),dp(44)));
   if(drafts.isEmpty()){
    ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);LinearLayout list=column();list.setPadding(dp(20),dp(12),dp(20),dp(18));scroll.addView(list,new ScrollView.LayoutParams(-1,-2));body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));add(list,storyTabs());gap(list,19);add(list,storyText("YOUR STORY · 24 HOURS",10,0xffff8693,true));gap(list,7);add(list,storyText("What’s your moment?",28,STORY_FG,true));gap(list,7);add(list,storyText("Pick a photo or video, add your personality, and share.",13,STORY_MUTED,false));gap(list,18);
    LinearLayout drop=column();drop.setGravity(Gravity.CENTER);drop.setPadding(dp(16),dp(18),dp(16),dp(18));GradientDrawable back=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff36252f,0xff1b1d24});back.setCornerRadius(dp(24));back.setStroke(dp(1),0xff62636c,dp(6),dp(5));drop.setBackground(back);
    FrameLayout art=new FrameLayout(activity);TextView rear=storyText("▶",27,Color.WHITE,true);rear.setRotation(14);rear.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffb36b94,0xff473854}));FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(dp(66),dp(75),Gravity.RIGHT|Gravity.CENTER_VERTICAL);rp.rightMargin=dp(8);art.addView(rear,rp);TextView front=storyText("▧",36,Color.WHITE,true);front.setRotation(-12);GradientDrawable fd=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffff8e9a,0xffb34168});fd.setCornerRadius(dp(16));fd.setStroke(dp(1),0xfffac3ce);front.setBackground(fd);FrameLayout.LayoutParams fp=new FrameLayout.LayoutParams(dp(66),dp(75),Gravity.LEFT|Gravity.CENTER_VERTICAL);fp.leftMargin=dp(8);art.addView(front,fp);drop.addView(art,new LinearLayout.LayoutParams(dp(116),dp(94)));gap(drop,6);add(drop,storyText("Choose photos or videos",17,STORY_FG,true));gap(drop,6);add(drop,storyText("Select one photo or video from your device",12,STORY_MUTED,false));gap(drop,14);drop.addView(storyButton("＋ Open gallery  →",true,this::pick),new LinearLayout.LayoutParams(dp(170),dp(44)));drop.setOnClickListener(v->pick());add(list,drop);gap(list,12);
    LinearLayout media=row();media.addView(storyButton("Photo gallery",false,()->pickType("image/*")),new LinearLayout.LayoutParams(0,dp(54),1));hgap(media,8);media.addView(storyButton("Video gallery",false,()->pickType("video/*")),new LinearLayout.LayoutParams(0,dp(54),1));add(list,media);gap(list,10);add(list,storyText("Up to 50 MB · Videos up to 30 seconds",11,STORY_MUTED,false));gap(list,14);add(list,storyButton(storyMusic==null?"Choose music from Prangon Originals":"♫ "+storyMusic.track.title,this.storyMusic!=null,this::pickMusic));return;
   }
   Draft d=drafts.get(0);FrameLayout stage=new FrameLayout(activity);stage.setBackgroundColor(0xff08090c);body.addView(stage,new LinearLayout.LayoutParams(-1,0,1));FrameLayout mediaFrame=new FrameLayout(activity){@Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w),height=MeasureSpec.getSize(h);int mw=Math.min(width,Math.round(height*9f/16));super.onMeasure(MeasureSpec.makeMeasureSpec(mw,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.round(mw*16f/9),MeasureSpec.EXACTLY));}};mediaFrame.setBackground(shape(0xff171820,18,0));mediaFrame.setClipToOutline(true);FrameLayout.LayoutParams m=new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER);m.setMargins(dp(8),dp(8),dp(8),dp(8));stage.addView(mediaFrame,m);
   if(d.video()){VideoView video=new VideoView(activity);player=video;mediaFrame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));video.setOnPreparedListener(mp->{if(player==video)video.seekTo(1);});video.setOnErrorListener((mp,w,e)->{message("This video cannot be previewed on this device.");return true;});try{video.setVideoURI(Uri.fromFile(d.working));}catch(Exception ignored){}TextView play=storyButton("▶",false,()->{if(player==video){if(video.isPlaying())video.pause();else video.start();}});play.setContentDescription("Play or pause preview");mediaFrame.addView(play,new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.CENTER));}
   else{ImageView photo=new ImageView(activity);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);mediaFrame.addView(photo,new FrameLayout.LayoutParams(-1,-1));ProgressBar spin=new ProgressBar(activity);mediaFrame.addView(spin,new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.CENTER));NativePhotoEditor.Edit edit=d.edit.copy();String owner=viewer;try{work.execute(()->{try{Bitmap bm=NativePhotoEditor.preview(d.source,edit,1080);activity.runOnUiThread(()->{if(active(token,owner)){spin.setVisibility(View.GONE);photo.setImageBitmap(bm);}else bm.recycle();});}catch(Exception|OutOfMemoryError ex){activity.runOnUiThread(()->{if(active(token,owner)){spin.setVisibility(View.GONE);message("Couldn't preview photo");}});}});}catch(RejectedExecutionException ignored){}}
   if(!caption.isEmpty()){TextView over=storyText(caption,19,Color.WHITE,true);over.setMaxLines(4);over.setShadowLayer(dp(3),0,dp(1),Color.BLACK);over.setBackground(shape(0x85000000,12,0));over.setPadding(dp(8),dp(6),dp(8),dp(6));FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);cp.setMargins(dp(14),0,dp(14),dp(22));mediaFrame.addView(over,cp);}
   LinearLayout rail=column();rail.setPadding(0,dp(4),0,0);if(d.video()){tool(rail,"✂","Trim",()->trimDialog(d));}else{tool(rail,"Aa","Text",()->textDialog(d));tool(rail,"☺","Sticker",()->emojiDialog(d));tool(rail,"◐","Filter",()->new AlertDialog.Builder(activity).setTitle("Filter").setItems(new String[]{"Original","Warm","Cool","B&W","Vivid","Fade"},(x,n)->{d.edit.filter=new String[]{"Original","Warm","Cool","B&W","Vivid","Fade"}[n];render();}).show());tool(rail,"⤢","Crop",()->cropDialog(d));tool(rail,"↻","Rotate",()->{d.edit.rotation=(d.edit.rotation+90)%360;render();});}tool(rail,"♫","Music",this::pickMusic);tool(rail,"✎","Caption",this::captionSheet);ScrollView railScroll=new ScrollView(activity);railScroll.setFillViewport(false);railScroll.setVerticalScrollBarEnabled(false);railScroll.addView(rail);FrameLayout.LayoutParams tools=new FrameLayout.LayoutParams(dp(58),-1,Gravity.RIGHT|Gravity.TOP);tools.setMargins(0,dp(9),dp(8),dp(6));stage.addView(railScroll,tools);
   LinearLayout bottom=column();bottom.setPadding(dp(12),dp(8),dp(12),dp(12));bottom.setBackgroundColor(0xff191a20);add(body,bottom);if(storyMusic!=null){LinearLayout music=row();music.addView(storyButton("♫ "+storyMusic.track.title,false,this::pickMusic),new LinearLayout.LayoutParams(0,dp(44),1));hgap(music,5);music.addView(storyButton("×",false,()->{storyMusic=null;render();}),new LinearLayout.LayoutParams(dp(44),dp(44)));add(bottom,music);gap(bottom,6);}if(d.video()&&d.duration>30000){add(bottom,storyText("Trim to 30 seconds or less",12,0xffff8693,true));gap(bottom,5);}
   LinearLayout utilities=row();utilities.addView(storyButton("Replace media",false,this::pick),new LinearLayout.LayoutParams(0,dp(44),1));hgap(utilities,6);utilities.addView(storyButton("Reset edits",false,()->{d.edit=new NativePhotoEditor.Edit();caption="";render();}),new LinearLayout.LayoutParams(0,dp(44),1));add(bottom,utilities);gap(bottom,8);LinearLayout share=row();share.addView(storyButton(NativeContentApi.CLOSE.equals(audience)?"★ Close Friends  ▾":"◎ Public  ▾",false,this::audiencePicker),new LinearLayout.LayoutParams(0,dp(52),1));hgap(share,8);share.addView(storyButton("Share story  →",true,this::publish),new LinearLayout.LayoutParams(0,dp(52),1));add(bottom,share);
 }
 private void tool(LinearLayout rail,String glyph,String name,Runnable click){TextView b=storyButton(glyph+"\n"+name,false,click);b.setTextSize(11);b.setPadding(dp(1),dp(4),dp(1),dp(4));b.setContentDescription(name);rail.addView(b,new LinearLayout.LayoutParams(dp(54),dp(52)));gap(rail,6);}
 private int storyClip(){if(!drafts.isEmpty()&&drafts.get(0).video())return (int)Math.max(1,Math.min(NativeMusicMetadata.MAX_STORY_CLIP,drafts.get(0).duration));return NativeMusicMetadata.PHOTO_CLIP;}
 private void pickMusic(){if(dialog==null||!active(generation,viewer)||!"story".equals(mode))return;pause();final int token=generation;final String owner=viewer;musicPicker.open(true,storyClip(),storyMusic,selection->{if(active(token,owner)){storyMusic=selection;render();}});}
 private void chooseMode(String next){
   if(mode.equals(next)||busy)return;
   if(!drafts.isEmpty()||!caption.trim().isEmpty()||storyMusic!=null){
     new AlertDialog.Builder(activity).setTitle("Switch format?").setMessage("The current draft will be cleared.").setNegativeButton("Keep draft",null).setPositiveButton("Switch",(d,w)->{for(Draft old:drafts){old.source.delete();if(!old.working.equals(old.source))old.working.delete();}drafts.clear();caption="";storyMusic=null;selected=0;mode=next;render();}).show();
   }else{storyMusic=null;mode=next;render();}
 }
 private void cropDialog(Draft d){
   final String[] options={"Original","Square","4:5","9:16"};new AlertDialog.Builder(activity).setTitle("Crop ratio").setItems(options,(x,which)->{d.edit.crop=options[which];render();}).setNegativeButton("Cancel",null).show();
 }
 private void textDialog(Draft d){EditText field=new EditText(activity);field.setText(d.edit.text);field.setHint("Text on photo");field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(180)});field.setMinLines(2);new AlertDialog.Builder(activity).setTitle("Photo text").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Apply",(x,w)->{d.edit.text=field.getText().toString().trim();render();}).show();}
 private void emojiDialog(Draft d){String[] options={"None","❤️","😂","✨","🔥","🎉","🌿","😎"};new AlertDialog.Builder(activity).setTitle("Add sticker").setItems(options,(x,n)->{d.edit.emoji=n==0?"":options[n];render();}).setNegativeButton("Cancel",null).show();}
 private void trimDialog(Draft d){
   if(!"video/mp4".equals(d.mime)){message("Lossless trimming currently supports MP4 video only.");return;}
   LinearLayout form=column();form.setPadding(dp(18),dp(9),dp(18),dp(9));EditText start=number("Start seconds","0"),end=number("End seconds",String.format(Locale.US,"%.2f",d.duration/1000.0));add(form,label("Start (seconds)",13,text,true));add(form,start);gap(form,7);add(form,label("End (seconds)",13,text,true));add(form,end);gap(form,7);add(form,label("Trim starts at the preceding video keyframe, so the actual start may be earlier.",12,muted,false));
   new AlertDialog.Builder(activity).setTitle("Trim MP4 video").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Trim",(dia,n)->{
     try{long a=Math.round(Double.parseDouble(start.getText().toString())*1000),b=Math.min(d.duration,Math.round(Double.parseDouble(end.getText().toString())*1000));if(a<0||b<=a||b>d.duration)throw new IllegalArgumentException();doTrim(d,a,b);}catch(Exception ex){message("Choose a valid start and end.");}
   }).show();
 }
 private EditText number(String hint,String value){EditText e=new EditText(activity);e.setHint(hint);e.setText(value);e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);return e;}
 private void doTrim(Draft d,long start,long end){
   if(busy||draftDir==null)return;busy=true;String owner=viewer;File output=new File(draftDir,"trim-"+UUID.randomUUID()+".mp4");int token=++generation;loading("Trimming video…");
   try{work.execute(()->{try{NativeVideoTrimmer.Result actual=NativeVideoTrimmer.trim(d.working,output,start,end);activity.runOnUiThread(()->{if(active(token,owner)){if(!d.working.equals(d.source))d.working.delete();d.working=actual.file;d.duration=actual.durationMs;busy=false;message(String.format(Locale.US,"Video trimmed: %.1f seconds (keyframe %.1f s)",actual.durationMs/1000.0,actual.actualStartMs/1000.0));render();}else output.delete();});}catch(Exception ex){output.delete();activity.runOnUiThread(()->{if(active(token,owner)){busy=false;message(error(ex));render();}});}});}catch(RejectedExecutionException ignored){busy=false;render();}
 }
 private void pick(){pickType("reel".equals(mode)?"video/*":"*/*");}
 private void pickType(String selectedType){
   if(busy||dialog==null)return;int remaining="post".equals(mode)?10-drafts.size():1;if(remaining<=0)return;
   Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(selectedType);if("*/*".equals(selectedType))i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"});i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,"post".equals(mode));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);pickerPending=true;
   try{activity.startActivityForResult(i,PICK_REQUEST);}catch(Exception ex){pickerPending=false;message("Photo picker isn't available.");}
 }
 boolean handleActivityResult(int request,int result,Intent intent){
   if(request!=PICK_REQUEST)return false;
   if(!pickerPending||dialog==null||result!=Activity.RESULT_OK||intent==null||!Objects.equals(viewer,api.userId())){pickerPending=false;return true;}pickerPending=false;
   ArrayList<Uri> uris=new ArrayList<>();if(intent.getClipData()!=null){for(int n=0;n<intent.getClipData().getItemCount();n++){Uri u=intent.getClipData().getItemAt(n).getUri();if(u!=null)uris.add(u);}}else if(intent.getData()!=null)uris.add(intent.getData());if(uris.isEmpty())return true;
   int max="post".equals(mode)?10-drafts.size():1;if(max<=0)return true;String owner=viewer,type=mode;File dir=draftDir;int token=++generation;busy=true;loading("Reading selected media…");
   try{work.execute(()->{ArrayList<Draft> added=new ArrayList<>();ArrayList<String> errors=new ArrayList<>();
     for(Uri uri:uris.subList(0,Math.min(max,uris.size()))){try{added.add(copy(uri,dir,type));}catch(Exception ex){errors.add(error(ex));}}
     activity.runOnUiThread(()->{if(!active(token,owner)){for(Draft d:added)d.source.delete();return;}busy=false;if(!added.isEmpty()){if(!"post".equals(mode)){for(Draft old:drafts){old.source.delete();if(!old.working.equals(old.source))old.working.delete();}drafts.clear();}selected=drafts.size();drafts.addAll(added);}if(!errors.isEmpty())message(errors.get(0));render();});
   });}catch(RejectedExecutionException ignored){busy=false;render();}return true;
 }
 private Draft copy(Uri uri,File dir,String type)throws Exception{
   if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("Choose media from the device picker");
   String hinted=activity.getContentResolver().getType(uri);String initial=hinted!=null&&NativeContentApi.videoMime(hinted)?NativeContentApi.extension(hinted):"bin";
   File f=new File(dir,UUID.randomUUID()+"."+initial);boolean complete=false;
   try{
     try(InputStream in=activity.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(f)){
       if(in==null)throw new IOException("Media could not be opened");byte[] buf=new byte[65536];long count=0;int n;while((n=in.read(buf))!=-1){if(n==0)continue;count+=n;if(count>NativeContentApi.MAX_FILE)throw new IOException("Each file must be 50 MB or less");out.write(buf,0,n);}
     }
     if(f.length()==0)throw new IOException("Selected media is empty");
     BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getAbsolutePath(),opts);String mime=opts.outMimeType;long duration=0;
     if(opts.outWidth>0&&opts.outHeight>0&&NativeContentApi.photoMime(mime)){if("reel".equals(type))throw new IOException("A reel needs a video");}
     else if(hinted!=null&&NativeContentApi.videoMime(hinted)){duration=NativeVideoTrimmer.duration(f);mime=hinted;}
     else throw new IOException("Choose a supported photo or video");
     complete=true;return new Draft(f,mime,duration);
   }finally{if(!complete)f.delete();}
 }
 private void loading(String message){stop();body.removeAllViews();for(int i=0;i<header.getChildCount();i++)header.getChildAt(i).setEnabled(false);dialog.setCancelable(false);LinearLayout center=column();center.setGravity(Gravity.CENTER);center.setPadding(dp(20),dp(20),dp(20),dp(20));body.addView(center,new LinearLayout.LayoutParams(-1,-1));ProgressBar p=new ProgressBar(activity);p.setIndeterminateTintList(ColorStateList.valueOf(accent));center.addView(p,new LinearLayout.LayoutParams(dp(34),dp(34)));gap(center,11);add(center,label(message,15,"story".equals(mode)?STORY_MUTED:muted,false));}
 private void publish(){
   if(busy||dialog==null||draftDir==null)return;
   if("story".equals(mode)&&drafts.size()!=1){message("Choose one photo or video.");return;}
   if("reel".equals(mode)&&(drafts.size()!=1||!drafts.get(0).video())){message("Choose one video.");return;}
   if("story".equals(mode)&&drafts.get(0).video()&&drafts.get(0).duration>30_000){message("Trim the video to 30 seconds or less.");return;}
   if("post".equals(mode)&&drafts.isEmpty()&&caption.trim().isEmpty()){message("Write something or choose media.");return;}
   final String owner=viewer,shareMode=mode,shareAudience=audience,shareCaption=caption;final NativeMusicCatalog.Selection soundtrack="story".equals(mode)?storyMusic:null;final int soundtrackClip=storyClip();final ArrayList<Draft> snapshot=new ArrayList<>(drafts);final File dir=draftDir;
   busy=true;int token=++generation;loading("Preparing media…");
   try{io.execute(()->{ArrayList<File> rendered=new ArrayList<>();
     try{NativeContentApi.viewer(api,owner);ArrayList<NativeContentApi.Asset> assets=new ArrayList<>();
       for(Draft d:snapshot){File file=d.working;String mime=d.mime;if(!d.video()&&d.edit.changed()){file=new File(dir,"edited-"+UUID.randomUUID()+".jpg");NativePhotoEditor.render(d.source,d.edit.copy(),file);rendered.add(file);mime="image/jpeg";}
         assets.add(new NativeContentApi.Asset(file,mime,NativeContentApi.extension(mime),d.duration));}
       NativeContentApi.publish(api,owner,shareMode,shareAudience,shareCaption,assets,soundtrack==null?null:soundtrack.wire(soundtrackClip));
       activity.runOnUiThread(()->{if(active(token,owner)){message("Shared successfully");clear();if(onShared!=null)onShared.run();}});
     }catch(Exception|OutOfMemoryError ex){activity.runOnUiThread(()->{if(active(token,owner)){busy=false;message(error(ex));dialog.setCancelable(true);render();}});}
     finally{for(File f:rendered)f.delete();}
   });}catch(RejectedExecutionException ignored){busy=false;dialog.setCancelable(true);render();}
 }
 private static String error(Throwable e){String s=e.getMessage();return s==null?"Something went wrong. Try again.":s.substring(0,Math.min(s.length(),180));}
 private void message(String s){Toast.makeText(activity,s,Toast.LENGTH_LONG).show();}
 private int dp(float n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
 private LinearLayout column(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.VERTICAL);return v;}
 private LinearLayout row(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
 private GradientDrawable shape(int color,int radius,int line){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(line!=0)d.setStroke(dp(1),line);return d;}
 private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setLineSpacing(dp(2),1);return t;}
 private TextView button(String s,boolean primary,Runnable action){TextView btn=label(s,13,primary?Color.WHITE:text,true);btn.setGravity(Gravity.CENTER);btn.setMinHeight(dp(44));btn.setPadding(dp(9),dp(6),dp(9),dp(6));btn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25ed3e53),shape(primary?accent:accentSoft,14,0),null));btn.setClickable(true);btn.setFocusable(true);btn.setOnClickListener(v->action.run());return btn;}
 private TextView choice(String s,boolean chosen,Runnable action){TextView btn=label(s,12,chosen?accent:muted,true);btn.setGravity(Gravity.CENTER);btn.setMinHeight(dp(44));btn.setBackground(shape(chosen?accentSoft:soft,12,chosen?accent:0));btn.setOnClickListener(v->action.run());btn.setFocusable(true);btn.setSelected(chosen);return btn;}
 private LinearLayout surface(LinearLayout parent){LinearLayout p=column();p.setPadding(dp(13),dp(13),dp(13),dp(13));p.setBackground(shape(card,18,border));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,0,0,dp(10));parent.addView(p,lp);return p;}
 private void add(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(-1,-2));}
 private void gap(LinearLayout p,int n){p.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(n)));}
 private void hgap(LinearLayout p,int n){p.addView(new View(activity),new LinearLayout.LayoutParams(dp(n),1));}
}
