package app.prangon.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.text.InputFilter;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.Executor;

/** Drop-in native dialogs. Host can call openNotes/openCloseFriends from its
 * own tab/profile menu without altering NativeActivity during integration. */
final class NativeSocialExtrasDialog {
    private final Activity activity; private final SupabaseApi api; private final NativeSocialExtras extras; private final Executor io; private final NativeMusicCatalog catalog; private final NativeMusicPicker musicPicker; private final NativeMusicPlayer notePlayer; private int generation; private final ArrayList<AlertDialog> dialogs=new ArrayList<>();
    private interface Work<T>{T run()throws Exception;}
    private interface Result<T>{void done(T value)throws Exception;}
    NativeSocialExtrasDialog(Activity activity,SupabaseApi api,Executor io){this.activity=activity;this.api=api;this.extras=new NativeSocialExtras(api);this.io=io;this.catalog=new NativeMusicCatalog(activity);this.musicPicker=new NativeMusicPicker(activity,catalog);this.notePlayer=new NativeMusicPlayer(activity,catalog);}
    void pause(){musicPicker.pause();notePlayer.stop();}
    void clear(){generation++;musicPicker.clear();notePlayer.stop();for(AlertDialog d:new ArrayList<>(dialogs))d.dismiss();dialogs.clear();}
    private AlertDialog track(AlertDialog d){dialogs.add(d);d.setOnDismissListener(v->{dialogs.remove(d);notePlayer.stop();});return d;}
    private void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    private <T> void run(Work<T> work,Result<T> result){
        final int g=generation;final String user=api.userId();io.execute(()->{try{if(!user.equals(api.userId()))return;T value=work.run();activity.runOnUiThread(()->{if(g==generation&&user.equals(api.userId())&&!activity.isFinishing())try{result.done(value);}catch(Exception e){message(e.getMessage());}});}catch(Exception e){activity.runOnUiThread(()->{if(g==generation&&user.equals(api.userId())&&!activity.isFinishing())message(e.getMessage()==null?"Couldn't complete that action":e.getMessage());});}});
    }
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout c=new LinearLayout(activity);c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(18),dp(10),dp(18),dp(12));return c;}
    private TextView text(String s){TextView t=new TextView(activity);t.setText(s);t.setTextSize(15);t.setPadding(0,dp(7),0,dp(7));return t;}
    private Button button(String s,Runnable action){Button b=new Button(activity);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;}
    private String name(JSONObject p){if(p==null)return "Prangon member";String n=p.optString("display_name","");if(n.isEmpty()||n.equals("null"))n=p.optString("username","Prangon member");return n;}
    void openNotes(){
        run(()->new Object[]{extras.activeNotes(),extras.following()},data->{
            JSONArray notes=(JSONArray)data[0],following=(JSONArray)data[1];Map<String,String> names=new HashMap<>();
            for(int i=0;i<following.length();i++){JSONObject row=following.getJSONObject(i);names.put(row.getString("friend_id"),name(row.optJSONObject("profiles")));}
            LinearLayout c=column();c.addView(button("Write or edit my note",this::openOwnNote));
            if(notes.length()==0)c.addView(text("No active notes. Notes disappear after 24 hours."));
            for(int i=0;i<notes.length();i++){
                JSONObject n=notes.getJSONObject(i);String owner=n.getString("user_id"),nid=n.getString("id");
                TextView who=text(owner.equals(api.userId())?"Your note":names.getOrDefault(owner,"Prangon member"));who.setTypeface(null,1);c.addView(who);
                c.addView(text(n.optString("content","")));if(!n.isNull("music")){
                    String raw=n.optString("music");NativeMusicCatalog.Track track=catalog.note(raw);
                    if(track!=null){Button play=button("♫ Play "+track.title,()->{});play.setOnClickListener(v->{if(track.id.equals(notePlayer.trackId())){notePlayer.stop();return;}notePlayer.play(new NativeMusicCatalog.Selection(track,0,1f,NativeMusicMetadata.NOTE_CLIP),NativeMusicMetadata.NOTE_CLIP,null,(playing,error)->{play.setText(playing?"Stop "+track.title:"♫ Play "+track.title);if(error!=null)message(error);});});c.addView(play);}
                    else c.addView(text(raw.startsWith(NativeMusicMetadata.NOTE_PREFIX)?"Music unavailable in this version":"Music label: "+raw+" (text only)"));
                }
                if(!owner.equals(api.userId()))c.addView(button("React",()->chooseReaction(nid)));
                View line=new View(activity);line.setBackgroundColor(0x22000000);c.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
            }
            ScrollView s=new ScrollView(activity);s.addView(c);
            track(new AlertDialog.Builder(activity).setTitle("Notes").setView(s).setPositiveButton("Refresh",(d,w)->openNotes()).setNegativeButton("Close",null).show());
        });
    }
    void openOwnNote(){
        run(()->extras.ownNote(),note->{
            LinearLayout c=column();EditText input=new EditText(activity);input.setHint("Share a short note");input.setText(note==null?"":note.optString("content"));input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});input.setMinLines(2);c.addView(input);
            c.addView(text("Audience"));Spinner audience=new Spinner(activity);ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Followers","Everyone","Close Friends"});audience.setAdapter(adapter);
            if(note!=null){String a=note.optString("audience");audience.setSelection(a.equals("everyone")?1:a.equals("close_friends")?2:0);}c.addView(audience);
            EditText emoji=new EditText(activity);emoji.setHint("Emoji (optional)");emoji.setText(note==null||note.isNull("emoji")?"":note.optString("emoji"));emoji.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});c.addView(emoji);
            final String[] music={note==null||note.isNull("music")?"":note.optString("music")};TextView musicLabel=text(musicTitle(music[0]));c.addView(musicLabel);
            Button chooseMusic=button("Choose music",()->{notePlayer.stop();NativeMusicCatalog.Track current=catalog.note(music[0]);musicPicker.open(false,NativeMusicMetadata.NOTE_CLIP,current==null?null:new NativeMusicCatalog.Selection(current,0,1f,NativeMusicMetadata.NOTE_CLIP),selection->{music[0]=selection==null?"":NativeMusicMetadata.noteValue(selection.track.id);musicLabel.setText(musicTitle(music[0]));});});c.addView(chooseMusic);c.addView(button("Remove music",()->{music[0]="";musicLabel.setText(musicTitle(""));notePlayer.stop();}));
            ScrollView form=new ScrollView(activity);form.addView(c);AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Your 24-hour note").setView(form).setNegativeButton("Cancel",null).setNeutralButton(note!=null?"Delete":null,null).setPositiveButton("Share",null).create();
            dialog.show();track(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String s=input.getText().toString().trim();if(s.isEmpty()){message("Write a note first");return;}int pos=audience.getSelectedItemPosition();run(()->extras.saveNote(s,NativeSocialExtras.AUDIENCES[pos],emoji.getText().toString(),music[0]),saved->{dialog.dismiss();message("Note shared");});});
            if(note!=null)dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->track(new AlertDialog.Builder(activity).setMessage("Delete your note?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->run(()->{extras.deleteOwnNote();return true;},ok->{dialog.dismiss();message("Note deleted");})).show()));
        });
    }
    private String musicTitle(String raw){if(raw==null||raw.isEmpty())return "No music selected";NativeMusicCatalog.Track track=catalog.note(raw);if(track!=null)return track.title+" · "+track.artist;if(raw.startsWith(NativeMusicMetadata.NOTE_PREFIX))return "Track unavailable in this version";return raw+" (legacy title, text only)";}
    private void chooseReaction(String noteId){
        String[] choices={"❤️","😂","🔥","👏","😮","🥹","Remove my reaction"};
        track(new AlertDialog.Builder(activity).setTitle("React to note").setItems(choices,(d,i)->run(()->{extras.react(noteId,i==choices.length-1?null:choices[i]);return true;},ok->message(i==choices.length-1?"Reaction removed":"Reaction added"))).show());
    }
    void openCloseFriends(){
        run(()->new JSONArray[]{extras.following(),extras.closeFriends()},data->{
            JSONArray following=data[0],selected=data[1];Set<String> current=new HashSet<>();for(int i=0;i<selected.length();i++)current.add(selected.getJSONObject(i).getString("friend_id"));
            ArrayList<String> ids=new ArrayList<>(),names=new ArrayList<>();for(int i=0;i<following.length();i++){JSONObject row=following.getJSONObject(i);ids.add(row.getString("friend_id"));names.add(name(row.optJSONObject("profiles")));}
            if(ids.isEmpty()){message("Follow someone before adding Close Friends.");return;}
            boolean[] checked=new boolean[ids.size()];for(int i=0;i<checked.length;i++)checked[i]=current.contains(ids.get(i));
            track(new AlertDialog.Builder(activity).setTitle("Close Friends").setMultiChoiceItems(names.toArray(new String[0]),checked,(d,index,value)->checked[index]=value).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->run(()->{
                int changes=0;for(int i=0;i<ids.size();i++)if(checked[i]!=current.contains(ids.get(i))){extras.setCloseFriend(ids.get(i),checked[i]);changes++;}return changes;
            },count->message(count==0?"No changes":"Close Friends updated"))).show());
        });
    }
}
