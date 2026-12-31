package app.prangon.android;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

/** Native carousel: real contain-fit photos, stable multi-image ratio,
 * lazy adjacent-only slides and native scrolling. Private authorization is
 * performed by the host for each visible item, not by the gallery. */
final class NativeFeedGallery extends FrameLayout {
 interface Loader{void load(ImageView target,JSONObject media,Runnable ready);}
 private final List<JSONObject> items;private final NativeDesign d;private final Loader loader;private final Runnable open;
 private final ArrayList<FrameLayout> slots=new ArrayList<>();private final Handler handler=new Handler(Looper.getMainLooper());
 private LinearLayout track,dots;private PagingScroll viewport;private TextView counter;private View prev,next;
 private int width,height,index;private boolean initialized;
 NativeFeedGallery(Context c,NativeDesign design,List<JSONObject> media,Loader loader,Runnable open){
  super(c);d=design;items=media;this.loader=loader;this.open=open;
  setBackground(d.shape(d.soft,10,d.line));setClipToOutline(true);
  if(media.size()>1){viewport=new PagingScroll(c);viewport.setHorizontalScrollBarEnabled(false);viewport.setOverScrollMode(OVER_SCROLL_NEVER);track=new LinearLayout(c);track.setOrientation(LinearLayout.HORIZONTAL);viewport.addView(track,new HorizontalScrollView.LayoutParams(-2,-1));addView(viewport,new FrameLayout.LayoutParams(-1,-1));
   prev=arrow("ChevronLeft",-1);next=arrow("ChevronRight",1);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(d.dp(44),d.dp(44),Gravity.START|Gravity.CENTER_VERTICAL);lp.leftMargin=d.dp(8);addView(prev,lp);lp=new FrameLayout.LayoutParams(d.dp(44),d.dp(44),Gravity.END|Gravity.CENTER_VERTICAL);lp.rightMargin=d.dp(8);addView(next,lp);
   counter=new TextView(c);counter.setTextColor(Color.WHITE);counter.setTextSize(12);counter.setTypeface(NativeDesign.font(c,true));counter.setPadding(d.dp(8),d.dp(4),d.dp(8),d.dp(4));counter.setBackground(d.shape(0x99111111,30,0x30ffffff));lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);lp.topMargin=d.dp(9);lp.rightMargin=d.dp(9);addView(counter,lp);
   dots=new LinearLayout(c);dots.setGravity(Gravity.CENTER);dots.setPadding(d.dp(4),0,d.dp(4),0);dots.setBackground(d.shape(0x99111111,30,0x30ffffff));lp=new FrameLayout.LayoutParams(-2,d.dp(28),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);lp.bottomMargin=d.dp(9);addView(dots,lp);
  }
 }
 private View arrow(String icon,int delta){FrameLayout f=new FrameLayout(getContext());f.setBackground(d.shape(0x99111111,40,0x30ffffff));View i=d.icon(icon,Color.WHITE);f.addView(i,new FrameLayout.LayoutParams(d.dp(22),d.dp(22),Gravity.CENTER));f.setContentDescription(delta<0?"Previous media":"Next media");f.setOnClickListener(v->go(index+delta));return f;}
 private int maxHeight(){return Math.min(d.dp(560),Math.round(getResources().getDisplayMetrics().heightPixels*.66f));}
 @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);if(w<=0||w==width&&initialized)return;width=w;initialized=true;
  if(items.size()==1){height=Math.min(maxHeight(),Math.round(w*.75f));setHeight(height);removeAllViews();FrameLayout cell=new FrameLayout(getContext());addView(cell,new FrameLayout.LayoutParams(-1,-1));mount(cell,0,true);}
  else {height=Math.min(maxHeight(),Math.round(w*1.25f));setHeight(height);track.removeAllViews();slots.clear();for(int i=0;i<items.size();i++){FrameLayout f=new FrameLayout(getContext());track.addView(f,new LinearLayout.LayoutParams(w,-1));slots.add(f);}viewport.post(()->{viewport.scrollTo(index*width,0);update();});}
 }
 private void setHeight(int h){android.view.ViewGroup.LayoutParams p=getLayoutParams();if(p!=null&&p.height!=h){p.height=h;setLayoutParams(p);}}
 private void mount(FrameLayout cell,int i,boolean single){if(cell.getChildCount()>0)return;JSONObject media=items.get(i);if("video".equals(NativeContentApi.str(media,"media_type"))){cell.setBackgroundColor(0xff101014);FrameLayout play=new FrameLayout(getContext());play.setBackground(d.shape(0x99111111,40,0x30ffffff));View icon=d.icon("Reels",Color.WHITE);play.addView(icon,new FrameLayout.LayoutParams(d.dp(34),d.dp(34),Gravity.CENTER));cell.addView(play,new FrameLayout.LayoutParams(d.dp(64),d.dp(64),Gravity.CENTER));cell.setOnClickListener(v->open.run());cell.setContentDescription("Play video");return;}
  ImageView photo=new ImageView(getContext());photo.setScaleType(ImageView.ScaleType.FIT_CENTER);cell.addView(photo,new FrameLayout.LayoutParams(-1,-1));cell.setOnClickListener(v->open.run());
  loader.load(photo,media,()->{if(single&&photo.getDrawable()!=null&&photo.isAttachedToWindow()){int iw=photo.getDrawable().getIntrinsicWidth(),ih=photo.getDrawable().getIntrinsicHeight();if(iw>0&&ih>0)setHeight(Math.max(d.dp(80),Math.min(maxHeight(),Math.round(width*(float)ih/iw))));}});
 }
 private void go(int i){if(viewport==null||i<0||i>=items.size())return;index=i;update();viewport.smoothScrollTo(i*width,0);}
 private void update(){if(slots.size()!=items.size())return;for(int i=0;i<slots.size();i++){FrameLayout cell=slots.get(i);if(Math.abs(i-index)<=1)mount(cell,i,false);else cell.removeAllViews();}
  prev.setVisibility(index==0?INVISIBLE:VISIBLE);next.setVisibility(index==items.size()-1?INVISIBLE:VISIBLE);counter.setText((index+1)+"/"+items.size());dots.removeAllViews();for(int i=0;i<items.size();i++){final int n=i;FrameLayout dot=new FrameLayout(getContext());View circle=new View(getContext());circle.setBackground(d.shape(i==index?Color.WHITE:0x88ffffff,12,0));dot.addView(circle,new FrameLayout.LayoutParams(d.dp(i==index?13:6),d.dp(6),Gravity.CENTER));dots.addView(dot,new LinearLayout.LayoutParams(d.dp(24),-1));dot.setContentDescription("View media "+(i+1));dot.setOnClickListener(v->go(n));}}
 @Override protected void dispatchDraw(Canvas canvas){int save=canvas.save();Path p=new Path();p.addRoundRect(new RectF(0,0,getWidth(),getHeight()),d.dp(10),d.dp(10),Path.Direction.CW);canvas.clipPath(p);super.dispatchDraw(canvas);canvas.restoreToCount(save);}
 @Override protected void onDetachedFromWindow(){handler.removeCallbacksAndMessages(null);super.onDetachedFromWindow();}
 private final class PagingScroll extends HorizontalScrollView{
  boolean dragging;int start;private final Runnable snap=()->{if(width>0&&!dragging){int target=Math.max(0,Math.min(items.size()-1,Math.round(getScrollX()/(float)width)));go(target);}};
  PagingScroll(Context c){super(c);}
  @Override public boolean onInterceptTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){start=index;dragging=true;handler.removeCallbacks(snap);}return super.onInterceptTouchEvent(e);}
  @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){dragging=true;start=index;handler.removeCallbacks(snap);}else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL){dragging=false;handler.removeCallbacks(snap);handler.postDelayed(snap,130);}return super.onTouchEvent(e);}
  @Override public void fling(int velocity){int target=Math.max(0,Math.min(items.size()-1,start+(velocity>0?1:-1)));go(target);}
  @Override protected void onScrollChanged(int x,int y,int oldx,int oldy){super.onScrollChanged(x,y,oldx,oldy);if(width>0){int active=Math.max(0,Math.min(items.size()-1,Math.round(x/(float)width)));if(active!=index){index=active;update();}}}
 }
}
