package app.prangon.android;

import android.app.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.*;

/** Native searchable Originals selection, actual preview and adjustable story clip. */
final class NativeMusicPicker {
    interface Chosen{void choose(NativeMusicCatalog.Selection selection);}
    private final Activity activity;private final NativeDesign design;private final NativeMusicCatalog catalog;private final NativeMusicPlayer player;
    private AlertDialog dialog;private LinearLayout list,editor;private EditText query;private Spinner category;
    private NativeMusicCatalog.Track chosen;private int offset,length;private float volume=1;private boolean story;private Chosen callback;
    NativeMusicPicker(Activity activity,NativeMusicCatalog catalog){this.activity=activity;design=new NativeDesign(activity);this.catalog=catalog;player=new NativeMusicPlayer(activity,catalog);}
    void pause(){player.stop();}
    void clear(){player.stop();AlertDialog old=dialog;dialog=null;if(old!=null)old.dismiss();list=null;editor=null;query=null;callback=null;}
    void open(boolean story,int clip,NativeMusicCatalog.Selection current,Chosen result){
        clear();this.story=story;length=Math.max(1,clip);callback=result;chosen=current==null?null:current.track;offset=current==null?0:current.fit(length).offsetMs;volume=current==null?1f:current.volume;
        LinearLayout root=column();root.setPadding(dp(14),dp(8),dp(14),dp(12));
        query=new EditText(activity);query.setHint("Search tracks or artists");query.setTextColor(design.ink);query.setHintTextColor(design.muted);query.setTextSize(14);query.setSingleLine(true);query.setPadding(dp(12),dp(9),dp(12),dp(9));query.setMinimumHeight(dp(46));query.setBackground(design.shape(design.soft,13,0));add(root,query);
        LinkedHashSet<String> categories=new LinkedHashSet<>();categories.add("All music");for(NativeMusicCatalog.Track t:catalog.tracks())categories.add(t.category);String[] groups=categories.toArray(new String[0]);
        category=new Spinner(activity);ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,groups);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);category.setAdapter(adapter);category.setContentDescription("Music category");category.setMinimumHeight(dp(46));add(root,category);
        ScrollView scroll=new ScrollView(activity);scroll.setVerticalScrollBarEnabled(false);list=column();scroll.addView(list);root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.min(310,activity.getResources().getConfiguration().screenHeightDp/3))));
        editor=column();editor.setPadding(0,dp(10),0,0);add(root,editor);
        AlertDialog next=new AlertDialog.Builder(activity).setTitle("Prangon Originals").setView(root).setNegativeButton("Cancel",null).setNeutralButton("Remove",(d,w)->{player.stop();Chosen listener=callback;if(listener!=null)listener.choose(null);}).setPositiveButton("Use track",null).create();
        dialog=next;next.setOnDismissListener(d->{if(dialog==next){player.stop();dialog=null;list=null;editor=null;query=null;callback=null;}});next.show();
        next.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(chosen!=null);
        next.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(chosen==null)return;Chosen listener=callback;NativeMusicCatalog.Selection selected=new NativeMusicCatalog.Selection(chosen,story?offset:0,story?volume:1f,length);player.stop();next.dismiss();if(listener!=null)listener.choose(selected);});
        query.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){renderList();}public void afterTextChanged(Editable e){}});
        category.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){renderList();}public void onNothingSelected(AdapterView<?> p){}});
        renderList();renderEditor();
    }
    private String time(int ms){int sec=Math.max(0,ms/1000);return String.format(Locale.US,"%d:%02d",sec/60,sec%60);}
    private void renderList(){if(list==null||query==null)return;list.removeAllViews();String q=query.getText().toString().trim().toLowerCase(Locale.ROOT),group=String.valueOf(category.getSelectedItem());int n=0;
        for(NativeMusicCatalog.Track track:catalog.tracks()){if(!"All music".equals(group)&&!track.category.equals(group))continue;if(!(track.title+" "+track.artist+" "+track.category).toLowerCase(Locale.ROOT).contains(q))continue;n++;LinearLayout row=row();row.setPadding(dp(4),dp(8),dp(4),dp(8));TextView art=label("♫",23,Color.WHITE,true);art.setGravity(Gravity.CENTER);int color=0xff797fa8;try{color=Color.parseColor(track.color);}catch(Exception ignored){}art.setBackground(design.shape(color,12,0));row.addView(art,new LinearLayout.LayoutParams(dp(46),dp(46)));hgap(row,10);LinearLayout copy=column();add(copy,label(track.title,15,design.ink,true));gap(copy,5);add(copy,label(track.category+" · "+time(track.durationMs),12,design.muted,false));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));TextView select=button(chosen==track?"✓":"Choose",chosen==track,()->{player.stop();chosen=track;offset=0;renderList();renderEditor();});select.setContentDescription("Choose "+track.title);row.addView(select,new LinearLayout.LayoutParams(-2,dp(44)));add(list,row);View line=new View(activity);line.setBackgroundColor(design.line);list.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
        if(n==0)add(list,label("No matching music.",14,design.muted,false));
    }
    private void renderEditor(){
        if(editor==null)return;editor.removeAllViews();if(dialog!=null)dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(chosen!=null);
        if(chosen==null){add(editor,label("Choose an original track to hear a preview.",13,design.muted,false));return;}
        add(editor,label(chosen.title+" · "+chosen.artist,14,design.ink,true));gap(editor,8);
        TextView preview=button("Play preview",false,()->{});preview.setOnClickListener(v->{if(player.playing()){player.stop();return;}NativeMusicCatalog.Selection selection=new NativeMusicCatalog.Selection(chosen,story?offset:0,story?volume:1f,length);player.play(selection,length,null,(playing,error)->{preview.setText(playing?"Stop preview":"Play preview");if(error!=null)Toast.makeText(activity,error,Toast.LENGTH_SHORT).show();});});add(editor,preview);
        if(!story){gap(editor,6);add(editor,label("Notes play the first 15 seconds. Legacy titles remain text only.",12,design.muted,false));return;}
        int clip=NativeMusicMetadata.clip(length,chosen.durationMs);int max=Math.max(0,chosen.durationMs-clip);offset=NativeMusicMetadata.offset(offset,chosen.durationMs,clip);
        gap(editor,7);TextView position=label("Clip "+time(offset)+" – "+time(offset+clip),13,design.ink,true);add(editor,position);
        SeekBar start=new SeekBar(activity);start.setMax(max);start.setProgress(offset);start.setEnabled(max>0);start.setContentDescription("Music clip start time");add(editor,start);
        start.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean fromUser){if(fromUser){player.stop();offset=value;position.setText("Clip "+time(offset)+" – "+time(offset+clip));}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
        TextView loudness=label("Music volume "+Math.round(volume*100)+"%",13,design.ink,true);add(editor,loudness);SeekBar gain=new SeekBar(activity);gain.setMax(100);gain.setProgress(Math.round(volume*100));gain.setContentDescription("Music volume");add(editor,gain);
        gain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean fromUser){if(fromUser){player.stop();volume=value/100f;loudness.setText("Music volume "+value+"%");}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
    }
    private int dp(float n){return design.dp(n);}
    private LinearLayout column(){LinearLayout c=new LinearLayout(activity);c.setOrientation(LinearLayout.VERTICAL);return c;}
    private LinearLayout row(){LinearLayout c=new LinearLayout(activity);c.setOrientation(LinearLayout.HORIZONTAL);c.setGravity(Gravity.CENTER_VERTICAL);return c;}
    private void add(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void gap(LinearLayout p,int h){p.addView(new View(activity),new LinearLayout.LayoutParams(-1,dp(h)));}
    private void hgap(LinearLayout p,int w){p.addView(new View(activity),new LinearLayout.LayoutParams(dp(w),1));}
    private TextView label(String name,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(name);t.setTextSize(size);t.setTextColor(color);t.setTypeface(null,bold?1:0);return t;}
    private TextView button(String name,boolean primary,Runnable r){TextView t=label(name,14,primary?Color.WHITE:design.ink,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(11),dp(9),dp(11),dp(9));t.setMinHeight(dp(44));t.setBackground(design.ripple(primary?NativeDesign.ACCENT:design.soft,13));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->r.run());return t;}
}
