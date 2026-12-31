package app.prangon.android;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.ColorFilter;

/** Theme IDs match the web profile schema. Decorative artwork is native Canvas:
 * no raster theme downloads, per-frame allocation or fake premium entitlement. */
final class NativeProfileThemes {
    static final String[] IDS={"default","nitro","ocean","rosewood","forest","aurora","yellow","mono"};
    static final String[] LABELS={"Default","Nitro","Jolchhobi","Rongchithi","Bonolota","Nishiprahar","Gold","Platinum"};
    static final int[][] LIGHT={{0xfff8e9e7,0xfff4f0ef},{0xff101319,0xff30343b,0xff080a0c},{0xffbce9e1,0xff69b6bb,0xff176d90},{0xffaa3c4a,0xffdc7767,0xfff7c6a8},{0xff234f3f,0xff7f9f66,0xffdce6a8},{0xff3e316d,0xff8271b8,0xffbfb3f4},{0xfffff3d4,0xfff9d78a,0xfffff6e8},{0xfff1f1f4,0xffc9cbd3,0xffe9eaee}};
    static final int[][] DARK={{0xff29272d,0xff17171c},{0xff101319,0xff30343b,0xff080a0c},{0xff183e46,0xff135c6b,0xff082a54},{0xff55243a,0xffa14a55,0xffbf795d},{0xff123c30,0xff365d3d,0xff8ca361},{0xff1c173b,0xff4e397e,0xff6251a4},{0xff382710,0xff66501f,0xff47331e},{0xff24262d,0xff43454e,0xff21232a}};
    static final int[] ACCENT_LIGHT={0xffed3e53,0xff252b34,0xff14788b,0xffa13b4e,0xff416d3a,0xff6650a6,0xffc58a25,0xff68707e};
    static final int[] ACCENT_DARK={0xffed3e53,0xfff4f6fa,0xff7fe5df,0xffffc1a3,0xffbce58e,0xffe0c6ff,0xfff2c66d,0xffd0d5de};
    static int index(String id,boolean verified){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(id))return i>=6&&!verified?0:i;return 0;}
    static int accent(int i,boolean dark){return (dark?ACCENT_DARK:ACCENT_LIGHT)[i];}
    static Drawable cover(int i,boolean dark){return new Artwork(i,dark);}
    private static final class Artwork extends Drawable {
        final int theme;final int[] colors;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final RectF bounds=new RectF();Shader shader;
        Artwork(int id,boolean dark){theme=id;colors=(dark?DARK:LIGHT)[id];}
        @Override protected void onBoundsChange(Rect b){bounds.set(b);shader=new LinearGradient(b.left,b.top,b.right,b.bottom,colors,null,Shader.TileMode.CLAMP);}
        @Override public void draw(Canvas c){
            paint.setShader(shader);paint.setStyle(Paint.Style.FILL);c.drawRect(bounds,paint);paint.setShader(null);
            float w=bounds.width(),h=bounds.height();c.save();c.clipRect(bounds);c.translate(bounds.left,bounds.top);
            paint.setColor(0x40ffffff);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,w/360));
            if(theme==2||theme==4||theme==5){for(int i=1;i<9;i++){float r=i*w/9;float x=theme==4?0:w*.83f,y=theme==2?h*1.12f:theme==4?h:h*.36f;c.drawOval(x-r,y-r*.62f,x+r,y+r*.62f,paint);}if(theme==5){paint.setStyle(Paint.Style.FILL);for(int i=0;i<16;i++)c.drawCircle(w*((i*37)%97)/97f,h*((i*23)%89)/89f,i%3==0?2.2f:1.2f,paint);}}
            if(theme==3){for(int i=-4;i<15;i++){float x=i*w/10;c.drawLine(x,h,x+h,0,paint);}}
            if(theme==1){paint.setColor(0x30ffffff);c.drawLine(w*.1f,h*.8f,w*.9f,h*.16f,paint);}
            c.restore();
        }
        @Override public void setAlpha(int a){paint.setAlpha(a);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.OPAQUE;}
    }
}
