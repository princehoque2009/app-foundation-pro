package app.prangon.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.Executor;


/** Real Notes and Close Friends data with native mobile bottom sheets matching
 * web NotesUI. Existing RLS, note/music and reaction contracts are unchanged. */
final class NativeSocialExtrasDialog {
    private final Activity activity;private final SupabaseApi api;private final NativeSocialExtras extras;private final Executor io;
    private final NativeDesign design;private final NativeMessenger.AvatarLoader avatars;
    private final NativeMusicCatalog catalog;private final NativeMusicPicker musicPicker;private final NativeMusicPlayer notePlayer;
    private int generation;private final ArrayList<Dialog> dialogs=new ArrayList<>();private Runnable notesChanged;
    interface ReplyLauncher {void reply(String owner,String text);}
    private ReplyLauncher replyLauncher;
    private static final String[] EMOJIS={"❤️","😂","🔥","✨","😊","😎","🎧"};
    private static final String[] AUDIENCE_NAMES={"Followers","Everyone","Close Friends"},AUDIENCE_DETAIL={"Your Messenger connections","Any signed-in member","Your chosen close friends"},AUDIENCE_ICONS={"Users","Globe","Lock"};
    interface Work<T>{T run()throws Exception;}interface Result<T>{void done(T value)throws Exception;}interface Failure{void fail();}
    static final class NoteData {final NativeChatApi.Person self;final JSONArray notes;final Map<String,NativeChatApi.Person> people;
        NoteData(NativeChatApi.Person self,JSONArray notes,Map<String,NativeChatApi.Person> people){this.self=self;this.notes=notes;this.people=people;}
        JSONObject own(){for(int i=0;i<notes.length();i++){JSONObject row=notes.optJSONObject(i);if(row!=null&&self!=null&&self.id.equals(row.optString("user_id")))return row;}return null;}
    }
    NativeSocialExtrasDialog(Activity activity,SupabaseApi api,Executor io){this(activity,api,io,null);}
    NativeSocialExtrasDialog(Activity activity,SupabaseApi api,Executor io,NativeMessenger.AvatarLoader shared){
        this.activity=activity;this.api=api;extras=new NativeSocialExtras(api);this.io=io;design=new NativeDesign(activity);avatars=shared!=null?shared:new NativeMessenger.AvatarLoader(activity,design,io);catalog=new NativeMusicCatalog(activity);musicPicker=new NativeMusicPicker(activity,catalog);notePlayer=new NativeMusicPlayer(activity,catalog);
    }
    void setOnNotesChanged(Runnable callback){notesChanged=callback;}
    void setReplyLauncher(ReplyLauncher callback){replyLauncher=callback;}
    void pause(){musicPicker.pause();notePlayer.stop();}
    void clear(){generation++;musicPicker.clear();notePlayer.stop();for(Dialog d:new ArrayList<>(dialogs))d.dismiss();dialogs.clear();avatars.clear();}
    private <D extends Dialog>D track(D d){dialogs.add(d);d.setOnDismissListener(v->{dialogs.remove(d);notePlayer.stop();});return d;}
    private void changed(){if(notesChanged!=null)notesChanged.run();}
    private void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    private <T> void run(Work<T> work,Result<T> result){run(work,result,()->{});}
    private <T> void run(Work<T> work,Result<T> result,Failure failure){
        final int g=generation;final String user=api.userId();io.execute(()->{try{if(!user.equals(api.userId()))return;T value=work.run();activity.runOnUiThread(()->{if(g==generation&&user.equals(api.userId())&&!activity.isFinishing())try{result.done(value);}catch(Exception e){failure.fail();message("Couldn't complete that action");}});}catch(Exception e){activity.runOnUiThread(()->{if(g==generation&&user.equals(api.userId())&&!activity.isFinishing()){failure.fail();message("Couldn't complete that action. Please try again.");}});}});
    }
    NoteData loadNotes()throws Exception{
        final String actor=SupabaseApi.uuid(api.userId());NativeChatApi.Person me=new NativeChatApi.Person(api.profile(actor));JSONArray notes=extras.activeNotes(),following=extras.following();Map<String,NativeChatApi.Person> people=new LinkedHashMap<>();people.put(actor,me);
        for(int i=0;i<following.length();i++){JSONObject row=following.getJSONObject(i),p=row.optJSONObject("profiles");if(p!=null)try{NativeChatApi.Person person=new NativeChatApi.Person(p);people.put(person.id,person);}catch(Exception ignored){}}
        // Only owners of RLS-authorized active notes, including Close Friends
        // authors who do not happen to be in this viewer's following list.
        for(int i=0;i<notes.length();i++){String owner=SupabaseApi.uuid(notes.getJSONObject(i).getString("user_id"));if(!people.containsKey(owner))try{people.put(owner,new NativeChatApi.Person(api.profile(owner)));}catch(Exception ignored){}}
        if(!actor.equals(api.userId()))throw new SecurityException("Account changed");return new NoteData(me,notes,people);
    }
    private int dp(float n){return design.dp(n);}
    private LinearLayout column(){LinearLayout c=new LinearLayout(activity);c.setOrientation(LinearLayout.VERTICAL);return c;}
    private LinearLayout row(){LinearLayout r=new LinearLayout(activity);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(NativeDesign.font(activity,bold));t.setIncludeFontPadding(false);return t;}
    private void add(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void gap(LinearLayout p,int h){p.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(h)));}
    private void wide(LinearLayout p,int w){p.addView(new View(activity),new LinearLayout.LayoutParams(dp(w),1));}
    private void line(LinearLayout p){View v=new View(activity);v.setBackgroundColor(design.line);p.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private View glyph(String key,int col){return NativeMessenger.glyph(activity,design,key,col);}
    private TextView button(String s,boolean primary,Runnable action){TextView b=label(s,14,primary?Color.WHITE:design.ink,true);b.setGravity(Gravity.CENTER);b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setMinHeight(dp(46));b.setBackground(primary?design.coralGradient(15):design.shape(design.soft,15,0));b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->action.run());return b;}
    private String value(JSONObject n,String key){return n==null||n.isNull(key)?"":n.optString(key,"");}
    private String first(String n){return n==null||n.isEmpty()?"Member":n.split(" ")[0];}
    private View picture(NativeChatApi.Person p,boolean own,boolean close,int size){
        FrameLayout ring=new FrameLayout(activity);ring.setPadding(dp(2),dp(2),dp(2),dp(2));ring.setBackground(design.shape(design.card,100,close?0xff20a66b:own?NativeDesign.ACCENT:design.line));ring.addView(avatars.avatar(p==null?(own?"You":"Member"):p.name,p==null?"":p.avatar,size),new FrameLayout.LayoutParams(-1,-1));return ring;
    }
    private LinearLayout speech(String content,String emoji,String music,boolean compact,boolean placeholder){
        LinearLayout b=column();b.setPadding(dp(compact?7:15),dp(compact?6:11),dp(compact?7:15),dp(compact?6:11));GradientDrawable bg=design.shape(design.card,compact?15:21,design.line);float r=dp(compact?15:21),small=dp(compact?7:8);bg.setCornerRadii(new float[]{r,r,r,r,r,r,small,small});b.setBackground(bg);b.setElevation(dp(compact?2:3));b.setGravity(Gravity.CENTER);
        TextView text=label((emoji.isEmpty()?"":emoji+" ")+content,compact?11:16,placeholder?design.muted:design.ink,!placeholder);text.setGravity(Gravity.CENTER);text.setMaxLines(compact?3:6);text.setEllipsize(TextUtils.TruncateAt.END);add(b,text);
        if(!music.isEmpty()){gap(b,3);TextView song=label("♫ "+musicTitle(music),compact?9:11,design.muted,false);song.setMaxLines(1);song.setEllipsize(TextUtils.TruncateAt.END);song.setGravity(Gravity.CENTER);add(b,song);}
        return b;
    }
    View notesStrip(NoteData data){
        LinearLayout section=column();section.setPadding(dp(2),dp(5),dp(2),dp(6));LinearLayout heading=row();TextView title=label("Notes",12,design.ink,true);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));heading.addView(glyph("Clock",design.muted),new LinearLayout.LayoutParams(dp(12),dp(12)));wide(heading,4);heading.addView(label("24h updates",10,design.muted,false));add(section,heading);
        HorizontalScrollView hsv=new HorizontalScrollView(activity);hsv.setHorizontalScrollBarEnabled(false);LinearLayout cards=row();cards.setGravity(Gravity.TOP);cards.setPadding(0,dp(4),0,dp(4));JSONObject own=data==null?null:data.own();
        cards.addView(noteCard(data==null?null:data.self,own,true),new LinearLayout.LayoutParams(dp(94),dp(137)));
        int shown=0;if(data!=null)for(int i=0;i<data.notes.length();i++){JSONObject note=data.notes.optJSONObject(i);if(note==null||api.userId().equals(note.optString("user_id")))continue;NativeChatApi.Person p=data.people.get(note.optString("user_id"));wide(cards,5);cards.addView(noteCard(p,note,false),new LinearLayout.LayoutParams(dp(94),dp(137)));shown++;}
        if(shown==0){LinearLayout empty=column();empty.setPadding(dp(14),dp(30),dp(8),0);add(empty,label(data==null?"Notes":"No new notes.",12,design.ink,true));gap(empty,5);add(empty,label(data==null?"Tap your note to share a thought.":"Notes from friends appear here.",11,design.muted,false));cards.addView(empty,new LinearLayout.LayoutParams(dp(170),dp(126)));}
        hsv.addView(cards,new HorizontalScrollView.LayoutParams(-2,-2));add(section,hsv);return section;
    }
    private View noteCard(NativeChatApi.Person p,JSONObject note,boolean own){
        LinearLayout c=column();c.setGravity(Gravity.CENTER_HORIZONTAL);c.setPadding(dp(2),0,dp(2),0);FrameLayout bubbleFrame=new FrameLayout(activity);String content=note==null?"Share a thought…":value(note,"content");LinearLayout bubble=speech(content,value(note,"emoji"),value(note,"music"),true,note==null);
        FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(90),-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);bp.bottomMargin=dp(8);bubbleFrame.addView(bubble,bp);View dot=new View(activity);dot.setBackground(design.shape(design.card,50,design.line));FrameLayout.LayoutParams dotP=new FrameLayout.LayoutParams(dp(8),dp(8),Gravity.BOTTOM|Gravity.START);dotP.leftMargin=dp(15);dotP.bottomMargin=dp(4);bubbleFrame.addView(dot,dotP);c.addView(bubbleFrame,new LinearLayout.LayoutParams(-1,dp(68)));
        FrameLayout portrait=new FrameLayout(activity);portrait.addView(picture(p,own,"close_friends".equals(value(note,"audience")),55),new FrameLayout.LayoutParams(dp(55),dp(55),Gravity.CENTER));
        if(own){TextView action=label(note==null?"+":"✎",13,Color.WHITE,true);action.setGravity(Gravity.CENTER);action.setBackground(design.shape(NativeDesign.ACCENT,100,design.bg));portrait.addView(action,new FrameLayout.LayoutParams(dp(21),dp(21),Gravity.BOTTOM|Gravity.END));}c.addView(portrait,new LinearLayout.LayoutParams(dp(59),dp(55)));gap(c,4);
        TextView who=label(own?"Your note":first(p==null?"Prangon member":p.name),11,design.ink,true);who.setMaxLines(1);who.setEllipsize(TextUtils.TruncateAt.END);who.setGravity(Gravity.CENTER);add(c,who);c.setContentDescription(own?(note==null?"Create a note":"Edit your note"):"Read note from "+(p==null?"Prangon member":p.name));c.setClickable(true);c.setFocusable(true);c.setOnClickListener(v->{if(own)openOwnNote();else openAuthorizedNote(note);});return c;
    }
    private final class Sheet{
        final Dialog dialog;final LinearLayout shell,body,footer;final ScrollView scroll;
        Sheet(String title,String subtitle){
            dialog=new Dialog(activity);shell=column();GradientDrawable shape=design.shape(design.bg,27,design.line);float r=dp(27);shape.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});shell.setBackground(shape);
            View grip=new View(activity);grip.setBackground(design.shape(design.muted,100,0));LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(36),dp(4));gp.gravity=Gravity.CENTER;gp.topMargin=dp(9);shell.addView(grip,gp);
            LinearLayout head=row();head.setPadding(dp(14),dp(8),dp(14),dp(10));LinearLayout words=column();TextView t=label(title,20,design.ink,true);t.setTypeface(NativeDesign.weight(activity,780));add(words,t);if(!subtitle.isEmpty()){gap(words,4);add(words,label(subtitle,11,design.muted,false));}head.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            FrameLayout x=new FrameLayout(activity);x.setBackground(design.shape(design.soft,100,design.line));x.addView(glyph("X",design.ink),new FrameLayout.LayoutParams(dp(19),dp(19),Gravity.CENTER));x.setContentDescription("Close note sheet");x.setOnClickListener(v->dialog.dismiss());head.addView(x,new LinearLayout.LayoutParams(dp(44),dp(44)));add(shell,head);line(shell);
            scroll=new ScrollView(activity);scroll.setFillViewport(false);body=column();body.setPadding(dp(14),dp(10),dp(14),dp(12));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            line(shell);footer=column();footer.setPadding(dp(14),dp(10),dp(14),dp(13));add(shell,footer);
        }
        void show(){dialog.setContentView(shell);track(dialog);dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);window.setGravity(Gravity.BOTTOM);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);int height=activity.getResources().getDisplayMetrics().heightPixels;window.setLayout(-1,Math.min(dp(720),(int)(height*.89f)));window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams lp=window.getAttributes();lp.dimAmount=.42f;window.setAttributes(lp);}}
    }
    void openNotes(){run(this::loadNotes,data->{Sheet sheet=new Sheet("Notes","Visible for 24 hours");add(sheet.body,notesStrip(data));if(data.notes.length()==0){gap(sheet.body,8);add(sheet.body,label("No active notes. Share a thought with your friends.",13,design.muted,false));}add(sheet.footer,button("Write or edit my note",true,()->{sheet.dialog.dismiss();openOwnNote();}));gap(sheet.footer,6);add(sheet.footer,button("Refresh",false,()->{sheet.dialog.dismiss();openNotes();}));sheet.show();});}
    void openOwnNote(){run(()->new Object[]{extras.ownNote(),new NativeChatApi.Person(api.profile(api.userId()))},data->showComposer((JSONObject)data[0],(NativeChatApi.Person)data[1]));}
    private LinearLayout preview(NativeChatApi.Person person,String content,String emoji,String music,boolean own,boolean close){
        LinearLayout p=column();p.setGravity(Gravity.CENTER_HORIZONTAL);p.setPadding(dp(12),dp(10),dp(12),dp(12));p.setBackground(design.shape(design.accentSoft,21,design.line));TextView caption=label(own?"Preview":"24h update",10,design.muted,true);add(p,caption);gap(p,6);LinearLayout b=speech(content.isEmpty()?"Your thoughts go here…":content,emoji,music,false,content.isEmpty());p.addView(b,new LinearLayout.LayoutParams(-2,-2));gap(p,9);p.addView(picture(person,own,close,59),new LinearLayout.LayoutParams(dp(59),dp(59)));gap(p,5);TextView who=label(person==null?"You":person.name,12,design.ink,true);who.setGravity(Gravity.CENTER);add(p,who);return p;
    }
    void showComposer(JSONObject note,NativeChatApi.Person me){
        boolean editing=note!=null;Sheet sheet=new Sheet(editing?"Edit note":"New note","◷  Visible for 24 hours");
        String[] emoji={value(note,"emoji")},music={value(note,"music")};int[] audience={Arrays.asList(NativeSocialExtras.AUDIENCES).indexOf(value(note,"audience"))};if(audience[0]<0)audience[0]=0;
        FrameLayout previewSlot=new FrameLayout(activity);add(sheet.body,previewSlot);gap(sheet.body,11);add(sheet.body,label("Your note",12,design.ink,true));gap(sheet.body,5);
        LinearLayout field=column();field.setBackground(design.shape(design.card,15,design.line));EditText input=new EditText(activity);input.setSingleLine(false);input.setMinLines(2);input.setMaxLines(3);input.setTextColor(design.ink);input.setHintTextColor(design.muted);input.setTextSize(15);input.setTypeface(NativeDesign.font(activity,false));input.setPadding(dp(12),dp(10),dp(12),dp(2));input.setBackgroundColor(Color.TRANSPARENT);input.setHint("What's on your mind?");input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});input.setText(value(note,"content"));input.setContentDescription("Your note");add(field,input);TextView count=label(input.length()+"/60",11,design.muted,false);count.setGravity(Gravity.END);count.setPadding(0,dp(2),dp(11),dp(7));add(field,count);add(sheet.body,field);gap(sheet.body,10);add(sheet.body,label("Add a little feeling",12,design.ink,true));gap(sheet.body,5);
        HorizontalScrollView hsv=new HorizontalScrollView(activity);hsv.setHorizontalScrollBarEnabled(false);LinearLayout emos=row();TextView[] buttons=new TextView[EMOJIS.length];hsv.addView(emos);add(sheet.body,hsv);gap(sheet.body,10);
        LinearLayout options=column();options.setPadding(dp(3),dp(3),dp(3),dp(3));options.setBackground(design.shape(design.card,16,design.line));add(sheet.body,options);TextView musicDetail=label(musicTitle(music[0]),11,design.muted,false),audienceTitle=label("",13,design.ink,true),audienceDetail=label("",11,design.muted,false);
        final TextView[] shareHolder=new TextView[1],playHolder=new TextView[1],removeHolder=new TextView[1];Runnable update=()->{previewSlot.removeAllViews();previewSlot.addView(preview(me,input.getText().toString().trim(),emoji[0],music[0],true,audience[0]==2));count.setText(input.length()+"/60");for(int i=0;i<buttons.length;i++)if(buttons[i]!=null)buttons[i].setBackground(design.shape(EMOJIS[i].equals(emoji[0])?design.accentSoft:design.soft,13,EMOJIS[i].equals(emoji[0])?NativeDesign.ACCENT:0));musicDetail.setText(musicTitle(music[0]));if(removeHolder[0]!=null)removeHolder[0].setVisibility(music[0].isEmpty()?View.GONE:View.VISIBLE);if(playHolder[0]!=null){NativeMusicCatalog.Track picked=catalog.note(music[0]);playHolder[0].setVisibility(picked==null?View.GONE:View.VISIBLE);playHolder[0].setText(picked!=null&&picked.id.equals(notePlayer.trackId())?"Stop preview":"Play music preview");}audienceTitle.setText("Share with "+AUDIENCE_NAMES[audience[0]]);audienceDetail.setText(AUDIENCE_DETAIL[audience[0]]);if(shareHolder[0]!=null){boolean valid=!input.getText().toString().trim().isEmpty();shareHolder[0].setEnabled(valid);shareHolder[0].setAlpha(valid?1f:.48f);}};
        for(int i=0;i<EMOJIS.length;i++){final int idx=i;TextView e=label(EMOJIS[i],20,design.ink,true);e.setGravity(Gravity.CENTER);e.setContentDescription("Emoji "+EMOJIS[i]);e.setOnClickListener(v->{emoji[0]=emoji[0].equals(EMOJIS[idx])?"":EMOJIS[idx];update.run();});buttons[i]=e;emos.addView(e,new LinearLayout.LayoutParams(dp(44),dp(44)));wide(emos,3);}
        add(options,setting("Music",label("Add music",13,design.ink,true),musicDetail,()->{notePlayer.stop();NativeMusicCatalog.Track selected=catalog.note(music[0]);musicPicker.open(false,NativeMusicMetadata.NOTE_CLIP,selected==null?null:new NativeMusicCatalog.Selection(selected,0,1f,NativeMusicMetadata.NOTE_CLIP),choice->{music[0]=choice==null?"":NativeMusicMetadata.noteValue(choice.track.id);update.run();});}));
        TextView previewMusic=button("Play music preview",false,()->{NativeMusicCatalog.Track track=catalog.note(music[0]);if(track==null)return;if(track.id.equals(notePlayer.trackId())){notePlayer.stop();update.run();return;}notePlayer.play(new NativeMusicCatalog.Selection(track,0,1f,NativeMusicMetadata.NOTE_CLIP),NativeMusicMetadata.NOTE_CLIP,null,(playing,error)->{update.run();if(error!=null)message(error);});});playHolder[0]=previewMusic;add(options,previewMusic);
        TextView removeMusic=label("Remove music",11,NativeDesign.ACCENT,true);removeMusic.setPadding(dp(14),dp(7),dp(14),dp(7));removeMusic.setOnClickListener(v->{music[0]="";notePlayer.stop();update.run();});removeHolder[0]=removeMusic;add(options,removeMusic);
        add(options,setting(AUDIENCE_ICONS[audience[0]],audienceTitle,audienceDetail,()->new AlertDialog.Builder(activity).setTitle("Share with").setSingleChoiceItems(AUDIENCE_NAMES,audience[0],(d,i)->{audience[0]=i;d.dismiss();update.run();}).setNegativeButton("Cancel",null).show()));
        input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){update.run();}public void afterTextChanged(Editable e){}});
        TextView share=button(editing?"Update note":"Share note",true,()->{String text=input.getText().toString().trim();if(text.isEmpty())return;TextView b=shareHolder[0];b.setEnabled(false);b.setText("Saving…");input.setEnabled(false);String e=emoji[0],m=music[0],a=NativeSocialExtras.AUDIENCES[audience[0]];run(()->extras.saveNote(text,a,e,m),saved->{sheet.dialog.dismiss();changed();message(editing?"Note updated":"Note shared");},()->{b.setText(editing?"Update note":"Share note");input.setEnabled(true);update.run();});});shareHolder[0]=share;add(sheet.footer,share);
        if(editing){gap(sheet.footer,4);TextView remove=button("Remove note",false,()->new AlertDialog.Builder(activity).setTitle("Remove your note?").setMessage("It will disappear immediately for everyone.").setNegativeButton("Keep note",null).setPositiveButton("Remove",(d,w)->run(()->{extras.deleteOwnNote();return true;},ok->{sheet.dialog.dismiss();changed();message("Note removed");})).show());remove.setTextColor(NativeDesign.ACCENT);remove.setBackgroundColor(Color.TRANSPARENT);add(sheet.footer,remove);}
        update.run();sheet.show();
    }
    private View setting(String iconName,TextView title,TextView subtitle,Runnable action){LinearLayout r=row();r.setPadding(dp(8),dp(6),dp(9),dp(6));FrameLayout box=new FrameLayout(activity);box.setBackground(design.shape(design.accentSoft,11,0));box.addView(glyph(iconName,design.ink),new FrameLayout.LayoutParams(dp(18),dp(18),Gravity.CENTER));r.addView(box,new LinearLayout.LayoutParams(dp(36),dp(36)));wide(r,10);LinearLayout words=column();add(words,title);gap(words,4);subtitle.setMaxLines(1);subtitle.setEllipsize(TextUtils.TruncateAt.END);add(words,subtitle);r.addView(words,new LinearLayout.LayoutParams(0,-2,1));r.addView(glyph("ChevronRight",design.muted),new LinearLayout.LayoutParams(dp(16),dp(16)));r.setMinimumHeight(dp(51));r.setClickable(true);r.setOnClickListener(v->action.run());return r;}
    private void openAuthorizedNote(JSONObject requested){
        String id=value(requested,"id");run(this::loadNotes,data->{for(int i=0;i<data.notes.length();i++){JSONObject current=data.notes.optJSONObject(i);if(current!=null&&id.equals(value(current,"id"))){showNote(data.people.get(value(current,"user_id")),current);return;}}message("This note is no longer available.");changed();});
    }
    private void showNote(NativeChatApi.Person person,JSONObject note){
        if(note==null)return;String owner=value(note,"user_id");if(owner.equals(api.userId())){openOwnNote();return;}
        Sheet sheet=new Sheet(person==null?"Note":person.name+"'s note","◷  24-hour update");add(sheet.body,preview(person,value(note,"content"),value(note,"emoji"),value(note,"music"),false,"close_friends".equals(value(note,"audience"))));gap(sheet.body,12);
        String raw=value(note,"music");NativeMusicCatalog.Track track=catalog.note(raw);if(track!=null){final TextView[] play={null};play[0]=button("♫ Play "+track.title,false,()->{if(track.id.equals(notePlayer.trackId())){notePlayer.stop();play[0].setText("♫ Play "+track.title);return;}notePlayer.play(new NativeMusicCatalog.Selection(track,0,1f,NativeMusicMetadata.NOTE_CLIP),NativeMusicMetadata.NOTE_CLIP,null,(playing,error)->{play[0].setText(playing?"Stop "+track.title:"♫ Play "+track.title);if(error!=null)message(error);});});add(sheet.body,play[0]);gap(sheet.body,10);}
        add(sheet.body,label("React to note",12,design.ink,true));gap(sheet.body,5);LinearLayout buttons=row();for(String reaction:NativeSocialExtras.REACTIONS){TextView b=label(reaction,21,design.ink,true);b.setGravity(Gravity.CENTER);b.setBackground(design.shape(design.soft,13,0));b.setContentDescription("React "+reaction);b.setOnClickListener(v->run(()->{extras.react(value(note,"id"),reaction);return true;},ok->{b.setBackground(design.shape(design.accentSoft,13,NativeDesign.ACCENT));message("Reaction added");}));buttons.addView(b,new LinearLayout.LayoutParams(0,dp(44),1));wide(buttons,3);}add(sheet.body,buttons);gap(sheet.body,7);TextView remove=button("Remove my reaction",false,()->{run(()->{extras.react(value(note,"id"),null);return true;},ok->{for(int i=0;i<buttons.getChildCount();i++)if(buttons.getChildAt(i) instanceof TextView)buttons.getChildAt(i).setBackground(design.shape(design.soft,13,0));message("Reaction removed");});});add(sheet.body,remove);
        if(replyLauncher!=null){EditText input=new EditText(activity);input.setSingleLine(true);input.setHint("Reply to note…");input.setTextSize(14);input.setTextColor(design.ink);input.setHintTextColor(design.muted);input.setPadding(dp(12),dp(10),dp(12),dp(10));input.setBackground(design.shape(design.card,13,design.line));add(sheet.footer,input);gap(sheet.footer,5);add(sheet.footer,button("Reply in chat",true,()->{String text=input.getText().toString().trim();if(text.isEmpty())return;sheet.dialog.dismiss();replyLauncher.reply(owner,text);}));}else add(sheet.footer,button("Close",false,sheet.dialog::dismiss));
        sheet.show();
    }
    private String musicTitle(String raw){if(raw==null||raw.isEmpty())return "Browse original tracks";NativeMusicCatalog.Track track=catalog.note(raw);if(track!=null)return track.title+" · "+track.artist;if(raw.startsWith(NativeMusicMetadata.NOTE_PREFIX))return "Track unavailable in this version";return raw+" (legacy title, text only)";}
    void openCloseFriends(){
        run(()->new JSONArray[]{extras.following(),extras.closeFriends()},data->{
            JSONArray following=data[0],selected=data[1];Set<String> current=new HashSet<>();for(int i=0;i<selected.length();i++)current.add(selected.getJSONObject(i).getString("friend_id"));
            Sheet sheet=new Sheet("Close Friends","Only people you choose can see your Close Friends notes");Set<String> checked=new LinkedHashSet<>(current);
            final ArrayList<String> eligible=new ArrayList<>();for(int i=0;i<following.length();i++){JSONObject r=following.getJSONObject(i);String id=r.getString("friend_id");JSONObject p=r.optJSONObject("profiles");if(p==null)continue;NativeChatApi.Person person=new NativeChatApi.Person(p);eligible.add(id);LinearLayout row=row();row.setPadding(dp(8),dp(8),dp(8),dp(8));row.addView(avatars.avatar(person.name,person.avatar,44),new LinearLayout.LayoutParams(dp(44),dp(44)));wide(row,12);LinearLayout words=column();add(words,label(person.name,14,design.ink,true));gap(words,3);add(words,label("@"+person.username,12,design.muted,false));row.addView(words,new LinearLayout.LayoutParams(0,-2,1));CheckBox cb=new CheckBox(activity);cb.setButtonTintList(ColorStateList.valueOf(0xff20a66b));cb.setChecked(current.contains(id));cb.setContentDescription("Include "+person.name);cb.setOnCheckedChangeListener((v,on)->{if(on)checked.add(id);else checked.remove(id);});row.addView(cb);add(sheet.body,row);}
            if(eligible.isEmpty())add(sheet.body,label("Follow someone before adding Close Friends.",14,design.muted,false));
            add(sheet.footer,button("Save",true,()->run(()->{int n=0;for(String id:eligible)if(checked.contains(id)!=current.contains(id)){extras.setCloseFriend(id,checked.contains(id));n++;}return n;},n->{sheet.dialog.dismiss();changed();message(n==0?"No changes":"Close Friends updated");})));sheet.show();
        });
    }
}
