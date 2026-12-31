package app.prangon.android;
import android.graphics.*;
import java.io.*;
import java.util.*;

/** Actual native bitmap transforms. Output JPEG is the file uploaded. */
final class NativePhotoEditor {
 static final class Edit {
   int rotation; String crop="Original",filter="Original",text="",emoji="";
   Edit copy(){Edit e=new Edit();e.rotation=rotation;e.crop=crop;e.filter=filter;e.text=text;e.emoji=emoji;return e;}
   boolean changed(){return rotation!=0||!"Original".equals(crop)||!"Original".equals(filter)||!text.isEmpty()||!emoji.isEmpty();}
 }
 static Bitmap preview(File input,Edit edit,int max)throws IOException{
   BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(input.getAbsolutePath(),o);
   if(o.outWidth<=0||o.outHeight<=0)throw new IOException("Photo couldn't be decoded");
   int sample=1;while(Math.max(o.outWidth,o.outHeight)/sample>max*1.4&&sample<32768)sample*=2;o.inJustDecodeBounds=false;o.inSampleSize=sample;
   Bitmap bm=BitmapFactory.decodeFile(input.getAbsolutePath(),o);if(bm==null)throw new IOException("Photo couldn't be decoded");
   // EXIF orientation is applied before the user-controlled crop/rotation.
   int orientation=1;try{android.media.ExifInterface exif=new android.media.ExifInterface(input.getAbsolutePath());orientation=exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1);}catch(Exception ignored){}
   Matrix orientationMatrix=new Matrix();switch(orientation){case 2:orientationMatrix.setScale(-1,1);break;case 3:orientationMatrix.setRotate(180);break;case 4:orientationMatrix.setScale(1,-1);break;case 5:orientationMatrix.setRotate(90);orientationMatrix.postScale(-1,1);break;case 6:orientationMatrix.setRotate(90);break;case 7:orientationMatrix.setRotate(-90);orientationMatrix.postScale(-1,1);break;case 8:orientationMatrix.setRotate(270);break;}
   if(orientation!=1){Bitmap b=Bitmap.createBitmap(bm,0,0,bm.getWidth(),bm.getHeight(),orientationMatrix,true);if(b!=bm)bm.recycle();bm=b;}
   if(edit.rotation%360!=0){Matrix m=new Matrix();m.postRotate(edit.rotation);Bitmap b=Bitmap.createBitmap(bm,0,0,bm.getWidth(),bm.getHeight(),m,true);if(b!=bm)bm.recycle();bm=b;}
   float ratio=ratio(edit.crop);if(ratio>0){int w=bm.getWidth(),h=bm.getHeight(),cw=w,ch=h;if(w/(float)h>ratio)cw=Math.max(1,Math.round(h*ratio));else ch=Math.max(1,Math.round(w/ratio));Bitmap b=Bitmap.createBitmap(bm,(w-cw)/2,(h-ch)/2,cw,ch);if(b!=bm)bm.recycle();bm=b;}
   float scale=Math.min(1f,max/(float)Math.max(bm.getWidth(),bm.getHeight()));if(scale<1){Bitmap b=Bitmap.createScaledBitmap(bm,Math.max(1,Math.round(bm.getWidth()*scale)),Math.max(1,Math.round(bm.getHeight()*scale)),true);if(b!=bm)bm.recycle();bm=b;}
   Bitmap result=Bitmap.createBitmap(bm.getWidth(),bm.getHeight(),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(result);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);canvas.drawColor(Color.WHITE);
   ColorMatrix matrix=filter(edit.filter);if(matrix!=null)p.setColorFilter(new ColorMatrixColorFilter(matrix));canvas.drawBitmap(bm,0,0,p);bm.recycle();p.setColorFilter(null);
   float w=result.getWidth(),h=result.getHeight();
   if(!edit.text.trim().isEmpty()){
     String caption=edit.text.trim();if(caption.length()>180)caption=caption.substring(0,180);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(Math.max(20,w/16));p.setTextAlign(Paint.Align.CENTER);p.setColor(Color.WHITE);p.setShadowLayer(3,0,2,Color.BLACK);
     List<String> lines=wrap(caption,p,w*.82f);float lineHeight=p.getTextSize()*1.25f,start=h*.78f-lines.size()*lineHeight/2;
     for(int n=0;n<Math.min(4,lines.size());n++)canvas.drawText(lines.get(n),w/2,start+n*lineHeight,p);p.clearShadowLayer();
   }
   if(!edit.emoji.isEmpty()){p.setTypeface(Typeface.DEFAULT);p.setTextSize(Math.max(40,w/7));p.setTextAlign(Paint.Align.CENTER);p.setColor(Color.WHITE);canvas.drawText(edit.emoji,w*.78f,h*.25f,p);}
   return result;
 }
 static float ratio(String crop){if("Square".equals(crop))return 1f;if("4:5".equals(crop))return .8f;if("9:16".equals(crop))return 9f/16f;return 0;}
 static ColorMatrix filter(String name){
   ColorMatrix m=new ColorMatrix();
   switch(name){
     case "B&W":m.setSaturation(0);return m;
     case "Vivid":m.setSaturation(1.45f);return m;
     case "Warm":return new ColorMatrix(new float[]{1.08f,0,0,0,6,0,1.02f,0,0,2,0,0,.88f,0,0,0,0,0,1,0});
     case "Cool":return new ColorMatrix(new float[]{.9f,0,0,0,0,0,1.02f,0,0,3,0,0,1.12f,0,4,0,0,0,1,0});
     case "Fade":return new ColorMatrix(new float[]{.84f,0,0,0,18,0,.84f,0,0,18,0,0,.84f,0,18,0,0,0,1,0});
     default:return null;
   }
 }
 static List<String> wrap(String value,Paint paint,float width){
   List<String> out=new ArrayList<>();StringBuilder line=new StringBuilder();
   for(String word:value.split("\\s+")){
     if(line.length()>0&&paint.measureText(line+" "+word)>width){out.add(line.toString());line.setLength(0);}
     if(line.length()>0)line.append(' ');
     for(int offset=0;offset<word.length();){int size=Character.charCount(word.codePointAt(offset));String cp=word.substring(offset,offset+size);if(line.length()>0&&paint.measureText(line+cp)>width){out.add(line.toString());line.setLength(0);}line.append(cp);offset+=size;}
   }if(line.length()>0)out.add(line.toString());if(out.size()>4){out=new ArrayList<>(out.subList(0,4));String last=out.get(3);while(!last.isEmpty()&&paint.measureText(last+"…")>width)last=last.substring(0,last.offsetByCodePoints(last.length(),-1));out.set(3,last+"…");}
   return out;
 }
 static File render(File input,Edit edit,File output)throws IOException{Bitmap image=preview(input,edit,1800);try(FileOutputStream out=new FileOutputStream(output)){if(!image.compress(Bitmap.CompressFormat.JPEG,92,out))throw new IOException("Could not save edited photo");}finally{image.recycle();}return output;}
}
