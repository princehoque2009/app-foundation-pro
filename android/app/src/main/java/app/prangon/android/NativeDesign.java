package app.prangon.android;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Exact Prangon web mobile palette, Inter font and native glass/vector
 * controls. Uses the project's real wordmark asset, never a WebView. */
final class NativeDesign {
 static final int ACCENT=0xffff4d5b;
 private static Typeface normal,bold;
 final Context context;final boolean dark;final int bg,card,ink,muted,line,soft,accentSoft,glass;
 NativeDesign(Context c){context=c;dark=(c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;bg=dark?0xff131316:0xfff9f7f6;card=dark?0xff1d1d20:Color.WHITE;ink=dark?0xfff6f1ef:0xff25201d;muted=dark?0xffa9a9b1:0xff6b615b;line=dark?0xff38383c:0xffe4e0dd;soft=dark?0xff27272a:0xffefedeb;accentSoft=dark?0xff42252c:0xffffe8eb;glass=dark?0x88212125:0xc1ffffff;}
 static Typeface font(Context c,boolean strong){try{if(normal==null)normal=Typeface.createFromAsset(c.getAssets(),"fonts/inter_regular.ttf");if(bold==null)bold=Typeface.createFromAsset(c.getAssets(),"fonts/inter_bold.ttf");return strong?bold:normal;}catch(RuntimeException e){return Typeface.create("sans-serif",strong?Typeface.BOLD:Typeface.NORMAL);}}
 static Typeface weight(Context c,int w){Typeface f=font(c,w>=650);if(Build.VERSION.SDK_INT>=28)try{return Typeface.create(f,w,false);}catch(Exception ignored){}return f;}
 int dp(float v){return Math.round(v*context.getResources().getDisplayMetrics().density);}
 GradientDrawable shape(int c,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
 RippleDrawable ripple(int color,int radius){return new RippleDrawable(ColorStateList.valueOf(dark?0x22ffffff:0x16ed3e53),shape(color,radius,0),null);}
 GradientDrawable page(){return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,dark?new int[]{0xff1b1418,0xff131316,0xff131316}:new int[]{0xfff9eeee,0xfff9f7f6,0xfff9f7f6});}
 GradientDrawable lens(boolean selected){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,selected?(dark?new int[]{0x26ffffff,0x0affffff}:new int[]{0x8cffffff,0x2bffffff}):(dark?new int[]{0x88333438,0x77424347}:new int[]{0xbfffffff,0xbee1dfdc,0xb8ffffff}));d.setCornerRadius(dp(999));d.setStroke(dp(1),dark?0x60ffffff:selected?0xddffffff:0xffd9d5d1);return d;}
 GradientDrawable headerGlass(){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,dark?new int[]{0xcc252427,0xcc1f1f22}:new int[]{0xe8ffffff,0xcfffffff});d.setCornerRadius(dp(24));long now=System.currentTimeMillis();boolean newYear=now>=1798653600000L&&now<1799604000000L;d.setStroke(dp(1),newYear?(dark?0xff68543a:0xffe7c7aa):(dark?0xff3d3a3c:0xffe8e1de));return d;}
 GradientDrawable coralGradient(int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffff4d5b,0xffff6a5b,0xffff9852});d.setCornerRadius(dp(radius));return d;}
 View wordmark(){ImageView logo=new ImageView(context);int id=context.getResources().getIdentifier("prangon_wordmark","drawable",context.getPackageName());if(id!=0)logo.setImageResource(id);logo.setScaleType(ImageView.ScaleType.FIT_START);logo.setContentDescription("Prangon");return logo;}
 View logo(int size){int id=context.getResources().getIdentifier("ic_launcher","mipmap",context.getPackageName());if(id!=0){ImageView image=new ImageView(context);image.setImageResource(id);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackground(shape(ACCENT,Math.max(11,size/4),0));image.setClipToOutline(true);image.setContentDescription("Prangon");return image;}TextView fallback=new TextView(context);fallback.setText("P");fallback.setTextSize(size*.55f);fallback.setTypeface(font(context,true));fallback.setTextColor(Color.WHITE);fallback.setGravity(Gravity.CENTER);fallback.setBackground(shape(ACCENT,Math.max(12,size/3),0));return fallback;}
 /** Native Canvas paths reproduce the website's 24px Lucide-style glyphs. */
 View icon(String name,int color){return new Icon(context,name,color);}
 static final class Icon extends View{
  String name;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  Icon(Context c,String name,int color){super(c);this.name=name;p.setColor(color);p.setStrokeWidth(1.8f);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);}
  void setGlyph(String n,int color){name=n;p.setColor(color);invalidate();}
  private void line(Canvas c,float x,float y,float a,float b){c.drawLine(x,y,a,b,p);}
  @Override protected void onDraw(Canvas c){super.onDraw(c);c.save();c.scale(getWidth()/24f,getHeight()/24f);Path x=new Path();
   switch(name){
    case "Home":x.moveTo(3,10);x.lineTo(12,3);x.lineTo(21,10);x.lineTo(21,20);x.quadTo(21,21,20,21);x.lineTo(15,21);x.lineTo(15,14);x.lineTo(9,14);x.lineTo(9,21);x.lineTo(4,21);x.quadTo(3,21,3,20);x.close();c.drawPath(x,p);break;
    case "Reels":c.drawCircle(12,12,9.5f,p);x.moveTo(10,8);x.lineTo(16,12);x.lineTo(10,16);x.close();c.drawPath(x,p);break;
    case "Create":case "Plus":line(c,12,5,12,19);line(c,5,12,19,12);break;
    case "Circles":c.drawCircle(9,7,3.7f,p);x.moveTo(2,21);x.lineTo(2,18);x.cubicTo(2,13,16,13,16,18);x.lineTo(16,21);c.drawPath(x,p);x.reset();x.moveTo(16,3.6f);x.cubicTo(20,4.5f,20,9,16,10.5f);x.moveTo(22,21);x.lineTo(22,18);x.cubicTo(22,15,20,14,18,14);c.drawPath(x,p);break;
    case "Chats":case "Comment":x.moveTo(21,11.5f);x.cubicTo(21,17,15.5f,21,10,20);x.lineTo(3,22);x.lineTo(5,16.2f);x.cubicTo(0,5,9,0,17,4);x.cubicTo(20,5.5f,21,8,21,11.5f);x.close();c.drawPath(x,p);break;
    case "Search":c.drawCircle(10.5f,10.5f,6.7f,p);line(c,16,16,21,21);break;
    case "Inbox":x.moveTo(4,17);x.cubicTo(7,15,6,11,7,7);x.cubicTo(8,2,16,2,17,7);x.cubicTo(18,11,17,15,20,17);x.close();c.drawPath(x,p);x.reset();x.moveTo(10,20);x.quadTo(12,22,14,20);c.drawPath(x,p);break;
    case "Menu":line(c,4,6,20,6);line(c,4,12,20,12);line(c,4,18,20,18);break;
    case "Back":line(c,19,12,5,12);line(c,5,12,11,6);line(c,5,12,11,18);break;
    case "More":p.setStyle(Paint.Style.FILL);c.drawCircle(12,5,1.45f,p);c.drawCircle(12,12,1.45f,p);c.drawCircle(12,19,1.45f,p);p.setStyle(Paint.Style.STROKE);break;
    case "Profile":c.drawCircle(12,12,9,p);c.drawCircle(12,9,3,p);x.moveTo(6,18);x.cubicTo(7,12,17,12,18,18);c.drawPath(x,p);break;
    case "Pen":x.moveTo(4,16);x.lineTo(15,5);x.lineTo(19,9);x.lineTo(8,20);x.lineTo(3,21);x.close();c.drawPath(x,p);line(c,13,21,21,21);break;
    case "Image":c.drawRoundRect(3,5,21,21,2,2,p);c.drawCircle(8,10,2,p);x.moveTo(3,18);x.lineTo(10,12);x.lineTo(15,17);x.lineTo(18,14);x.lineTo(21,17);c.drawPath(x,p);line(c,19,2,19,8);line(c,16,5,22,5);break;
    case "Heart":case "HeartFill":x.moveTo(12,21);x.cubicTo(9,18,2,13,2,8);x.cubicTo(2,2,9,1,12,6);x.cubicTo(15,1,22,2,22,8);x.cubicTo(22,13,15,18,12,21);x.close();if(name.endsWith("Fill"))p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;
    case "Bookmark":case "BookmarkFill":x.moveTo(6,3);x.lineTo(18,3);x.lineTo(18,21);x.lineTo(12,16);x.lineTo(6,21);x.close();if(name.endsWith("Fill"))p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;
    case "Share":c.drawCircle(18,5,2.7f,p);c.drawCircle(6,12,2.7f,p);c.drawCircle(18,19,2.7f,p);line(c,8.6f,13.5f,15.6f,17.5f);line(c,8.6f,10.5f,15.6f,6.5f);break;
    case "Mail":c.drawRoundRect(3,5,21,19,3,3,p);x.moveTo(3,7);x.lineTo(12,13);x.lineTo(21,7);c.drawPath(x,p);break;
    case "Lock":c.drawRoundRect(5,10,19,21,2,2,p);x.moveTo(8,10);x.lineTo(8,7);x.cubicTo(8,1,16,1,16,7);x.lineTo(16,10);c.drawPath(x,p);break;
    case "Eye":case "EyeOff":x.moveTo(2,12);x.cubicTo(8,3,16,3,22,12);x.cubicTo(16,21,8,21,2,12);c.drawPath(x,p);c.drawCircle(12,12,3,p);if("EyeOff".equals(name))line(c,3,3,21,21);break;
    case "Info":c.drawCircle(12,12,9,p);line(c,12,11,12,17);p.setStyle(Paint.Style.FILL);c.drawCircle(12,7.5f,1.1f,p);p.setStyle(Paint.Style.STROKE);break;
    case "Camera":c.drawRoundRect(2,6,22,21,2,2,p);c.drawCircle(12,13.5f,4,p);x.moveTo(6,6);x.lineTo(8,3);x.lineTo(16,3);x.lineTo(18,6);c.drawPath(x,p);break;
    case "ChevronLeft":line(c,15,5,8,12);line(c,8,12,15,19);break;
    case "ChevronRight":line(c,9,5,16,12);line(c,16,12,9,19);break;
    default:c.drawCircle(12,12,9,p);
   }c.restore();}
 }
}
