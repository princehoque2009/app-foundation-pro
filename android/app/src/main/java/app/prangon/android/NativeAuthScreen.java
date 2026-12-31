package app.prangon.android;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import java.util.concurrent.Executor;

/** Native sign-in, create account, confirmation, and password recovery surfaces. */
final class NativeAuthScreen {
    private enum Page { LOGIN,SIGNUP,CONFIRM,RECOVERY,CODE,RESET }
    private final Activity a;
    private final LinearLayout host;
    private final SupabaseApi api;
    private final Executor io;
    private final Runnable authenticated;
    private final NativeOAuth oauth=new NativeOAuth();
    private final boolean dark;
    private final NativeDesign design;private EditText loginAddress;
    private final int bg,card,ink,muted,border,accent=NativeDesign.ACCENT,soft;
    private LinearLayout panel;
    private TextView status;
    private Page page;
    private String email="";
    private boolean closed,busy;
    private int generation;
    private interface Job<T>{T run()throws Exception;}
    private interface Done<T>{void accept(T value)throws Exception;}
    NativeAuthScreen(Activity activity,LinearLayout root,SupabaseApi backend,Executor executor,Runnable onAuth){
        a=activity;host=root;api=backend;io=executor;authenticated=onAuth;design=new NativeDesign(a);
        dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=design.bg;card=design.card;ink=design.ink;muted=design.muted;border=design.line;soft=design.soft;
    }
    void show(){if(api.recoverySession())reset();else login();}
    void close(){generation++;closed=true;oauth.clear();if(panel!=null)clearPasswords(panel);}
    boolean back(){
        if(busy)return true;
        if(page==Page.LOGIN)return false;
        if(page==Page.RESET){new AlertDialog.Builder(a).setTitle("Cancel password reset?").setMessage("You will need a new verification code or recovery link.").setNegativeButton("Keep resetting",null).setPositiveButton("Cancel reset",(d,w)->run(()->{api.logout();return true;},ok->login())).show();}
        else login();
        return true;
    }
    private int dp(float v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private void add(View v){panel.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void gap(int h){View v=new View(a);panel.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private GradientDrawable shape(int color,int radius,int line){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(line!=0)d.setStroke(dp(1),line);return d;}
    private TextView text(String s,float size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextColor(color);v.setTextSize(size);v.setIncludeFontPadding(false);v.setTypeface(NativeDesign.font(a,bold));v.setLineSpacing(dp(2),1);return v;}
    private TextView button(String s,boolean primary,Runnable action){
        TextView b=text(s,15,primary?Color.WHITE:accent,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(48));b.setPadding(dp(12),dp(9),dp(12),dp(9));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ff6578),shape(primary?accent:soft,12,primary?0:border),null));b.setClickable(true);b.setFocusable(true);
        b.setOnClickListener(v->{if(!busy&&!closed)try{action.run();}catch(RuntimeException e){error(e.getMessage());}});return b;
    }
    private EditText field(String title,String hint,int type,String value){
        LinearLayout labelRow=new LinearLayout(a);labelRow.setOrientation(LinearLayout.HORIZONTAL);labelRow.setGravity(Gravity.CENTER_VERTICAL);labelRow.addView(text(title,14,ink,true),new LinearLayout.LayoutParams(0,-2,1));
        if(page==Page.LOGIN&&type==PASSWORD){TextView forgot=text("Forgot password?",12,accent,false);forgot.setMinHeight(dp(32));forgot.setGravity(Gravity.CENTER_VERTICAL);forgot.setOnClickListener(v->{email=loginAddress==null?"":value(loginAddress);recovery();});labelRow.addView(forgot,new LinearLayout.LayoutParams(-2,-2));}
        add(labelRow);gap(6);FrameLayout box=new FrameLayout(a);box.setBackground(shape(dark?0x8827272a:0x55efedeb,12,border));
        EditText e=new EditText(a);e.setSingleLine(true);e.setTextSize(14);e.setTextColor(ink);e.setHintTextColor(muted);e.setHint(type==PASSWORD&&page==Page.LOGIN?"••••••••":hint);e.setInputType(type);e.setTypeface(NativeDesign.font(a,false));e.setText(value);e.setBackgroundColor(Color.TRANSPARENT);boolean icon=type==EMAIL||type==PASSWORD;e.setPadding(dp(icon?46:13),dp(9),dp(type==PASSWORD?44:13),dp(9));e.setMinHeight(dp(48));box.addView(e,new FrameLayout.LayoutParams(-1,dp(48)));
        if(icon){View glyph=design.icon(type==EMAIL?"Mail":"Lock",muted);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(21),dp(21),Gravity.START|Gravity.CENTER_VERTICAL);lp.leftMargin=dp(15);box.addView(glyph,lp);}
        if(type==PASSWORD){FrameLayout eye=new FrameLayout(a);NativeDesign.Icon g=(NativeDesign.Icon)design.icon("Eye",muted);eye.addView(g,new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(44),dp(48),Gravity.END|Gravity.CENTER_VERTICAL);box.addView(eye,lp);eye.setContentDescription("Show password");eye.setOnClickListener(v->{boolean hidden=e.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod;e.setTransformationMethod(hidden?null:android.text.method.PasswordTransformationMethod.getInstance());e.setSelection(e.getText().length());g.setGlyph(hidden?"EyeOff":"Eye",muted);eye.setContentDescription(hidden?"Hide password":"Show password");});}
        if(Build.VERSION.SDK_INT>=26){if(type==EMAIL)e.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);else if(type==PASSWORD)e.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);}
        if(page==Page.LOGIN&&type==EMAIL)loginAddress=e;
        add(box);gap(15);return e;
    }
    private static final int EMAIL=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,PASSWORD=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private static String value(EditText e){return e.getText().toString();}
    private void build(Page next,String title,String subtitle){
        generation++;page=next;busy=false;loginAddress=null;if(panel!=null)clearPasswords(panel);host.removeAllViews();host.setBackground(design.page());
        ScrollView sc=new ScrollView(a);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);sc.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);host.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout outer=column();outer.setPadding(dp(16),dp(22),dp(16),dp(22));outer.setGravity(Gravity.CENTER);sc.addView(outer,new ScrollView.LayoutParams(-1,-2));
        panel=column();panel.setPadding(dp(30),dp(30),dp(30),dp(26));panel.setBackground(shape(dark?0xe81d1d20:0xf5ffffff,24,border));panel.setElevation(dp(7));LinearLayout.LayoutParams pl=new LinearLayout.LayoutParams(-1,-2);pl.gravity=Gravity.CENTER;outer.addView(panel,pl);
        FrameLayout markHolder=new FrameLayout(a);View mark=design.wordmark();FrameLayout.LayoutParams logo=new FrameLayout.LayoutParams(dp(157),dp(48),Gravity.CENTER);markHolder.addView(mark,logo);add(markHolder);gap(12);
        if(next==Page.LOGIN){TextView description=text("Welcome back! Sign in to continue",14,muted,false);description.setGravity(Gravity.CENTER);add(description);}
        else{TextView heading=text(title,22,ink,true);heading.setGravity(Gravity.CENTER);add(heading);gap(7);TextView description=text(subtitle,14,muted,false);description.setGravity(Gravity.CENTER);add(description);}
        gap(22);status=text("",13,accent,true);status.setVisibility(View.GONE);add(status);
        TextView support=text("Need help?  service.prangon@outlook.com",12,muted,false);support.setGravity(Gravity.CENTER);support.setPadding(0,dp(16),0,0);outer.addView(support,new LinearLayout.LayoutParams(-1,-2));support.setOnClickListener(v->{try{a.startActivity(new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:service.prangon@outlook.com")));}catch(Exception e){error("No email app available.");}});
    }
    private void clearPasswords(View view){
        if(view instanceof EditText){EditText e=(EditText)view;if((e.getInputType()&InputType.TYPE_MASK_VARIATION)==InputType.TYPE_TEXT_VARIATION_PASSWORD)e.setText("");}
        else if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)clearPasswords(g.getChildAt(i));}
    }
    private void error(String value){if(status!=null){status.setText(value==null||value.isEmpty()?"Couldn't complete that request. Try again.":value);status.setTextColor(accent);status.setVisibility(View.VISIBLE);}}
    private void progress(){status.setText("Please wait…");status.setTextColor(muted);status.setVisibility(View.VISIBLE);busy=true;((InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(panel.getWindowToken(),0);}
    private <T> void run(Job<T> job,Done<T> done){
        if(busy||closed)return;progress();final int g=generation;
        io.execute(()->{try{T data=job.run();a.runOnUiThread(()->{if(closed||g!=generation||a.isFinishing())return;busy=false;status.setVisibility(View.GONE);try{done.accept(data);}catch(Exception e){error(e.getMessage());}});}catch(Exception e){a.runOnUiThread(()->{if(!closed&&g==generation&&!a.isFinishing()){busy=false;error(e.getMessage());}});}});
    }
    private void login(){
        build(Page.LOGIN,"Welcome back","Your people. Your place.");
        EditText address=field("Email","you@example.com",EMAIL,email),password=field("Password","Enter your password",PASSWORD,"");
        add(button("Sign in",true,()->{email=AuthRules.email(value(address));String secret=value(password);if(secret.isEmpty())throw new IllegalArgumentException("Enter your password.");run(()->{api.login(email,secret);return true;},ok->{password.setText("");authenticated.run();});}));
        if(NativeAuthConfig.APP_CALLBACK_ENABLED&&NativeAuthConfig.GOOGLE_PROVIDER_ENABLED){gap(16);TextView or=text("or continue with",12,muted,false);or.setGravity(Gravity.CENTER);add(or);gap(12);add(button("Continue with Google",false,()->{try{a.startActivity(new Intent(Intent.ACTION_VIEW,oauth.google()));}catch(Exception ex){error("Couldn't open Google sign-in. Try email and password.");}}));}
        gap(21);TextView signup=text("Don't have an account?  Sign up",14,accent,false);signup.setGravity(Gravity.CENTER);signup.setPadding(0,dp(5),0,dp(5));signup.setOnClickListener(v->{email=value(address);signup();});add(signup);
    }
    private void signup(){
        build(Page.SIGNUP,"Join Prangon","Choose your account details.");
        EditText name=field("Display name","Your name",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS,"");
        EditText username=field("Username","letters, numbers, underscores",InputType.TYPE_CLASS_TEXT,"");
        EditText address=field("Email","you@example.com",EMAIL,email);
        EditText password=field("Password","8+ characters",PASSWORD,"");
        add(text("Use uppercase, lowercase, a number and a special character.",12,muted,false));gap(12);
        final String[] dob={""};TextView birth=button("Choose date of birth",false,()->{
            Calendar cutoff=Calendar.getInstance();cutoff.add(Calendar.YEAR,-13);
            DatePickerDialog picker=new DatePickerDialog(a,(dialog,y,m,d)->{dob[0]=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d);},cutoff.get(Calendar.YEAR),cutoff.get(Calendar.MONTH),cutoff.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(cutoff.getTimeInMillis());picker.setOnDismissListener(v->{if(!closed&&page==Page.SIGNUP&&!dob[0].isEmpty()&&panel.findViewWithTag("birth") instanceof TextView)((TextView)panel.findViewWithTag("birth")).setText(dob[0]);});picker.show();
        });birth.setTag("birth");add(birth);gap(13);
        add(button("Create account",true,()->{
            email=AuthRules.email(value(address));String secret=value(password),n=AuthRules.displayName(value(name)),u=AuthRules.username(value(username)),date=AuthRules.birthDate(dob[0]);AuthRules.password(secret);
            run(()->api.signup(email,secret,u,n,date),session->{password.setText("");if(session)authenticated.run();else confirm();});
        }));gap(19);TextView signin=text("Already have an account?  Sign in",14,accent,false);signin.setGravity(Gravity.CENTER);signin.setOnClickListener(v->login());add(signin);
        gap(12);add(text("You must be at least 13 years old.",12,muted,false));
    }
    private void confirm(){
        build(Page.CONFIRM,"Check your email","If your account needs verification, Prangon will send a confirmation link. Open it in your browser, then return here to sign in.");
        add(button("Return to sign in",true,this::login));gap(10);add(button("Resend confirmation email",false,()->run(()->{api.resendSignup(email);return true;},ok->{status.setText("If confirmation is pending, check your inbox and spam folder.");status.setVisibility(View.VISIBLE);})));
    }
    private void recovery(){
        build(Page.RECOVERY,"Reset your password","We'll send a secure recovery email if this address belongs to an account.");
        EditText address=field("Email","you@example.com",EMAIL,email);
        add(button("Send recovery email",true,()->{email=AuthRules.email(value(address));String challenge=null;
            if(NativeAuthConfig.APP_CALLBACK_ENABLED)try{challenge=oauth.begin(true).challenge;}catch(Exception e){error("Couldn't start recovery. Try again.");return;}
            final String value=challenge;run(()->{api.requestRecovery(email,value);return true;},ok->code());}));
        gap(10);add(button("Back to sign in",false,this::login));
    }
    private void code(){
        build(Page.CODE,"Check your inbox",NativeAuthConfig.APP_CALLBACK_ENABLED?"Open the recovery link on this device, or enter the verification code if your email contains one.":"Open the secure email link in your browser, then use Settings → Account to choose a new password. If your email includes a verification code, you can reset directly here.");
        EditText token=field("Verification code (if provided)","6–10 digits",InputType.TYPE_CLASS_NUMBER,"");
        add(button("Verify code",true,()->{String v=value(token).trim();run(()->{api.verifyRecoveryCode(email,v);return true;},ok->reset());}));
        gap(10);add(button("Return to sign in",false,this::login));
    }
    private void reset(){
        build(Page.RESET,"Choose a new password","Your recovery session is verified. Set a new password before returning to your account.");
        EditText first=field("New password","8+ characters",PASSWORD,""),second=field("Confirm new password","Repeat password",PASSWORD,"");
        add(button("Update password",true,()->{String secret=value(first);AuthRules.password(secret);if(!secret.equals(value(second)))throw new IllegalArgumentException("Passwords do not match.");run(()->{api.changePassword(secret);api.logout();return true;},ok->{login();error("Password updated. Sign in with your new password.");});}));
        gap(10);add(button("Cancel password reset",false,()->back()));
    }
    boolean acceptCallback(Uri uri){
        if(uri==null||!"app.prangon.android".equals(uri.getScheme())||!"auth".equals(uri.getHost()))return false;
        if(!NativeAuthConfig.APP_CALLBACK_ENABLED){error("Sign-in links to the native app are not configured yet.");return true;}
        try{NativeOAuth.Pending p=oauth.consume(uri);String code=uri.getQueryParameter("code");run(()->{api.exchangePkce(code,p.verifier,p.recovery);return true;},ok->{if(p.recovery)reset();else authenticated.run();});}
        catch(Exception e){error(e.getMessage());}
        return true;
    }
}
