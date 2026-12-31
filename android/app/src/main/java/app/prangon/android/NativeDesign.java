package app.prangon.android;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
/** Shared iOS-inspired native palette and touch targets, no web CSS. */
final class NativeDesign {
 static final int ACCENT=0xffed3e53;
 final Context context; final boolean dark; final int bg,card,ink,muted,line,soft,accentSoft,glass;
 NativeDesign(Context c){context=c;dark=(c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;bg=dark?0xff121216:0xfff7f6f5;card=dark?0xff202024:Color.WHITE;ink=dark?0xfff2f1f1:0xff252226;muted=dark?0xffa5a3ae:0xff756e75;line=dark?0xff343239:0xffe8e3e2;soft=dark?0xff29272d:0xfff0eded;accentSoft=dark?0xff42242d:0xffffe7ea;glass=dark?0xf5202024:0xf8ffffff;}
 int dp(float v){return Math.round(v*context.getResources().getDisplayMetrics().density);}
 GradientDrawable shape(int c,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
 RippleDrawable ripple(int color,int radius){return new RippleDrawable(ColorStateList.valueOf(dark?0x22ffffff:0x16ed3e53),shape(color,radius,0),null);}
 View logo(int size){int id=context.getResources().getIdentifier("ic_launcher","mipmap",context.getPackageName());if(id!=0){ImageView image=new ImageView(context);image.setImageResource(id);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackground(shape(ACCENT,Math.max(11,size/4),0));image.setClipToOutline(true);image.setContentDescription("Prangon");return image;}TextView fallback=new TextView(context);fallback.setText("P");fallback.setTextSize(size*.55f);fallback.setTypeface(null,Typeface.BOLD);fallback.setTextColor(Color.WHITE);fallback.setGravity(Gravity.CENTER);fallback.setBackground(shape(ACCENT,Math.max(12,size/3),0));return fallback;}
}
