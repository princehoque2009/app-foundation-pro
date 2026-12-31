package app.prangon.android;
import android.media.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Native MP4 keyframe-aligned trimming via MediaExtractor/MediaMuxer.
 * Does not pretend to transcode unsupported codecs, rotate, burn text or filter video.
 */
final class NativeVideoTrimmer {
 static final class Result{final File file;final long actualStartMs,durationMs;Result(File f,long s,long d){file=f;actualStartMs=s;durationMs=d;}}
 static long duration(File file)throws IOException {
   MediaMetadataRetriever r=new MediaMetadataRetriever();try{r.setDataSource(file.getAbsolutePath());String duration=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);String video=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);if(duration==null||!"yes".equals(video))throw new IOException("Couldn't read video");long d=Long.parseLong(duration);if(d<=0)throw new IOException("Invalid video duration");return d;}catch(RuntimeException e){throw new IOException("Unsupported video format",e);}finally{try{r.release();}catch(Exception ignored){}}
 }
 static Result trim(File input,File output,long startMs,long endMs)throws Exception{
   long duration=duration(input);if(startMs<0||endMs<=startMs||endMs>duration)throw new IllegalArgumentException("Choose an accurate trim range");
   MediaExtractor extractor=new MediaExtractor();MediaMuxer muxer=null;boolean started=false,complete=false;
   try{
    extractor.setDataSource(input.getAbsolutePath());int video=-1;
    for(int t=0;t<extractor.getTrackCount();t++){String mime=extractor.getTrackFormat(t).getString(MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith("video/")){video=t;break;}}
    if(video<0)throw new IOException("Video track unavailable");
    extractor.selectTrack(video);extractor.seekTo(startMs*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
    long actualStart=extractor.getSampleTime();extractor.unselectTrack(video);if(actualStart<0)throw new IOException("Trim start is unavailable");
    if(endMs*1000-actualStart<=0)throw new IOException("No video frames in selected range");
    muxer=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
    Map<Integer,Integer> tracks=new HashMap<>();int max=1024*1024;
    for(int t=0;t<extractor.getTrackCount();t++){MediaFormat format=extractor.getTrackFormat(t);String mime=format.getString(MediaFormat.KEY_MIME);if(mime==null||(!mime.startsWith("audio/")&&!mime.startsWith("video/")))continue;
      if(mime.startsWith("video/")&&t!=video)continue;
      try{tracks.put(t,muxer.addTrack(format));extractor.selectTrack(t);if(format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))max=Math.max(max,format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));}catch(RuntimeException unsupported){throw new IOException("This video codec cannot be trimmed without transcoding",unsupported);}
    }
    if(!tracks.containsKey(video))throw new IOException("Video track cannot be trimmed");
    MediaMetadataRetriever retriever=new MediaMetadataRetriever();try{retriever.setDataSource(input.getAbsolutePath());String rotate=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);if(rotate!=null){int n=Integer.parseInt(rotate);if(n==0||n==90||n==180||n==270)muxer.setOrientationHint(n);}}catch(Exception ignored){}finally{try{retriever.release();}catch(Exception ignored){}}
    if(max>16*1024*1024)throw new IOException("This video requires a larger encoder buffer than supported");
    ByteBuffer bytes=ByteBuffer.allocateDirect(Math.max(max,4*1024*1024));MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    muxer.start();started=true;extractor.seekTo(actualStart,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
    boolean wroteVideo=false;long last=actualStart;Map<Integer,Long> timestamps=new HashMap<>();
    while(true){int track=extractor.getSampleTrackIndex();long time=extractor.getSampleTime();if(track<0||time<0||time>=endMs*1000)break;if(time<actualStart||!tracks.containsKey(track)){extractor.advance();continue;}
      if(track==video&&!wroteVideo&&(extractor.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)==0){extractor.advance();continue;}
      long pts=time-actualStart;Long prior=timestamps.get(track);if(prior!=null&&pts<prior)throw new IOException("Video timestamps are not suitable for lossless trimming");
      bytes.clear();int size=extractor.readSampleData(bytes,0);if(size<0)break;if(size>bytes.capacity())throw new IOException("Video sample too large");
      int flags=(extractor.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0;
      if((extractor.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)throw new IOException("Encrypted video cannot be trimmed");if((extractor.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)!=0)throw new IOException("This codec requires transcoding to trim safely");
      info.set(0,size,pts,flags);muxer.writeSampleData(tracks.get(track),bytes,info);timestamps.put(track,pts);if(track==video)wroteVideo=true;last=Math.max(last,time);extractor.advance();
    }
    if(!wroteVideo)throw new IOException("No decodable video frames in selected range");
    muxer.stop();started=false;long outputDuration=duration(output);complete=true;return new Result(output,actualStart/1000,outputDuration);
   }finally{try{extractor.release();}catch(Exception ignored){}if(muxer!=null){if(started)try{muxer.stop();}catch(Exception ignored){}try{muxer.release();}catch(Exception ignored){}}if(!complete)output.delete();}
 }
}
