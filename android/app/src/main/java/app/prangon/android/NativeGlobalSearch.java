package app.prangon.android;
import android.app.Activity;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.concurrent.ExecutorService;

/** Search native posts and people without requesting hidden media metadata. */
final class NativeGlobalSearch {
    interface Host{void openProfile(String id);void openPost(String id);}
    private final NativeWorkspaceSurface ui;private final NativeSearchApi data;private final Host host;
    private Runnable pending;private int sequence;
    NativeGlobalSearch(Activity a,SupabaseApi api,ExecutorService io,Host host){ui=new NativeWorkspaceSurface(a,api,io);data=new NativeSearchApi(api);this.host=host;}
    void clear(){if(pending!=null)ui.handler.removeCallbacks(pending);pending=null;sequence++;ui.clear();}
    void close(){clear();ui.close();}
    void open(){
        if(!ui.api.signedIn())return;clear();ui.open("Search",false,null);
        LinearLayout controls=ui.card(ui.body);EditText search=ui.field("Search people or posts","",120,false);search.setSingleLine(true);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);ui.add(controls,search);ui.gap(controls,10);
        LinearLayout categories=ui.row();String[] groups={"All","People","Posts"};final String[] category={"All"};TextView[] chips=new TextView[groups.length];for(int i=0;i<groups.length;i++){String group=groups[i];chips[i]=ui.button(group,i==0,()->{});categories.addView(chips[i],new LinearLayout.LayoutParams(0,-2,1));if(i<groups.length-1)ui.hgap(categories,6);}ui.add(controls,categories);
        ui.gap(controls,10);String[] filters={"All","Photos","Videos","Reels","Text"};Spinner filter=ui.choices(filters);filter.setContentDescription("Post type");ui.add(controls,filter);
        LinearLayout results=ui.col();ui.add(ui.body,results);ui.add(results,ui.text("Find people by name or username, or discover posts by their caption.",14,ui.design.muted,false));
        Runnable execute=()->{
            int request=++sequence;String q=search.getText().toString(),kind=category[0],type=filters[filter.getSelectedItemPosition()];results.removeAllViews();
            if(NativeSearchApi.term(q).isEmpty()){ui.add(results,ui.text("Type a name or caption to begin.",14,ui.design.muted,false));return;}
            ui.add(results,ui.text("Searching…",14,ui.design.muted,false));
            ui.run(()->new JSONArray[]{"Posts".equals(kind)?new JSONArray():data.people(q),"People".equals(kind)?new JSONArray():data.posts(q,type)},value->{
                if(request!=sequence)return;results.removeAllViews();
                if(value[0].length()>0){ui.section(results,"People");LinearLayout rows=ui.card(results);for(int i=0;i<value[0].length();i++){JSONObject p=value[0].getJSONObject(i);String id=SupabaseApi.uuid(NativeAdminApi.s(p,"id"));ui.personRow(rows,p,p.optInt("followers_count")+" followers",()->{clear();host.openProfile(id);});}}
                if(value[1].length()>0){ui.section(results,"Posts");for(int i=0;i<value[1].length();i++){JSONObject post=value[1].getJSONObject(i);String id=SupabaseApi.uuid(NativeAdminApi.s(post,"id"));LinearLayout card=ui.card(results);JSONObject person=post.optJSONObject("profiles");String author=NativeAdminApi.name(person);String media=post.optBoolean("is_reel")?"Reel":NativeAdminApi.human(NativeAdminApi.s(post,"media_type"));if("Unavailable".equals(media))media="Text";ui.add(card,ui.text(author+"  ·  "+media+("close_friends".equals(NativeAdminApi.s(post,"visibility"))?"  ·  Close Friends":""),13,ui.design.muted,true));ui.gap(card,7);TextView caption=ui.text(NativeAdminApi.s(post,"caption"),15,ui.design.ink,false);caption.setMaxLines(4);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);ui.add(card,caption);ui.gap(card,9);ui.add(card,ui.button("Open post",false,()->{clear();host.openPost(id);}));}}
                if(value[0].length()==0&&value[1].length()==0)ui.add(results,ui.text("No matching people or posts.",15,ui.design.muted,false));
            },error->{if(request==sequence){results.removeAllViews();ui.add(results,ui.text(error.getMessage()==null?"Search unavailable.":error.getMessage(),14,ui.design.muted,false));ui.add(results,ui.button("Retry",false,()->{search.requestFocus();search.setText(q);}));}});
        };
        ui.watch(search,()->{sequence++;if(pending!=null)ui.handler.removeCallbacks(pending);pending=execute;ui.handler.postDelayed(execute,250);});
        search.setOnEditorActionListener((v,action,event)->{if(pending!=null)ui.handler.removeCallbacks(pending);execute.run();return true;});
        for(int i=0;i<chips.length;i++){String group=groups[i];TextView chip=chips[i];chip.setOnClickListener(v->{category[0]=group;for(TextView c:chips){boolean selected=c==chip;c.setTextColor(selected?android.graphics.Color.WHITE:ui.design.ink);c.setBackground(ui.design.ripple(selected?NativeDesign.ACCENT:ui.design.soft,15));}filter.setVisibility("People".equals(group)?View.GONE:View.VISIBLE);execute.run();});}
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View v,int p,long id){execute.run();}public void onNothingSelected(AdapterView<?> a){}});
    }
}
