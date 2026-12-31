package app.prangon.android;

import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Wire compatibility with web chatCrypto.ts. Encryption at rest, not E2EE:
 * the conversation UUID is the shared input, not a secret exchanged by users.
 * No encryption failure can ever produce plaintext on the write path. */
final class ChatCrypto {
    static final String PREFIX="enc:v1:";
    private static final byte[] SALT="prangon-messenger-v1".getBytes(StandardCharsets.UTF_8);
    private static final int ITERATIONS=100000, IV_BYTES=12, TAG_BYTES=16;
    private static final char[] B64="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private final SecureRandom random=new SecureRandom();
    // Memory-only, bounded to the active account/module lifecycle.
    private boolean closed;
    private final LinkedHashMap<String,byte[]> keys=new LinkedHashMap<String,byte[]>(16,.75f,true);
    private static String id(String value){
        if(value==null||!value.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))throw new IllegalArgumentException("Invalid conversation");
        return value; // exact wire string, no lowercasing or normalization
    }
    static boolean encrypted(String s){return s!=null&&s.startsWith(PREFIX);}
    private synchronized byte[] key(String conversation)throws GeneralSecurityException{
        if(closed)throw new GeneralSecurityException("Chat encryption closed");id(conversation);byte[] existing=keys.get(conversation);if(existing!=null)return existing.clone();
        // Android API 23 supports HmacSHA256, but the PBKDF2-HMAC-SHA256
        // SecretKeyFactory name is not universally available until API 26.
        // RFC 8018 PBKDF2 single 32-byte block, same UTF-8 input as WebCrypto.
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(conversation.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        byte[] input=Arrays.copyOf(SALT,SALT.length+4);input[input.length-1]=1;
        byte[] u=mac.doFinal(input),result=u.clone();
        for(int i=1;i<ITERATIONS;i++){if((i&1023)==0&&Thread.currentThread().isInterrupted()){Arrays.fill(u,(byte)0);Arrays.fill(result,(byte)0);throw new GeneralSecurityException("Encryption cancelled");}byte[] next=mac.doFinal(u);Arrays.fill(u,(byte)0);u=next;for(int j=0;j<result.length;j++)result[j]^=u[j];}
        Arrays.fill(u,(byte)0);
        if(keys.size()>=32){Iterator<byte[]> it=keys.values().iterator();byte[] oldest=it.next();it.remove();Arrays.fill(oldest,(byte)0);}
        keys.put(conversation,result);return result.clone();
    }
    String encrypt(String conversation,String plain)throws GeneralSecurityException{
        if(plain==null||plain.isEmpty())throw new IllegalArgumentException("Write a message");
        byte[] iv=new byte[IV_BYTES];random.nextBytes(iv);byte[] k=key(conversation);
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(TAG_BYTES*8,iv));
            byte[] ct=cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out=new byte[IV_BYTES+ct.length];System.arraycopy(iv,0,out,0,IV_BYTES);System.arraycopy(ct,0,out,IV_BYTES,ct.length);
            return PREFIX+encode(out);
        }finally{Arrays.fill(k,(byte)0);}
    }
    String decrypt(String conversation,String wire)throws GeneralSecurityException {
        if(!encrypted(wire))throw new GeneralSecurityException("Not a v1 ciphertext");
        if(wire.length()>1_500_000)throw new GeneralSecurityException("Message too large");
        final byte[] raw;
        try{raw=decode(wire.substring(PREFIX.length()));}catch(IllegalArgumentException e){throw new GeneralSecurityException("Invalid ciphertext");}
        if(raw.length<IV_BYTES+TAG_BYTES)throw new GeneralSecurityException("Invalid ciphertext");
        byte[] k=key(conversation);
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(TAG_BYTES*8,raw,0,IV_BYTES));
            byte[] plain=cipher.doFinal(raw,IV_BYTES,raw.length-IV_BYTES);
            try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(plain)).toString();}
            catch(CharacterCodingException e){throw new GeneralSecurityException("Invalid UTF-8 message");}
            finally{Arrays.fill(plain,(byte)0);}
        }finally{Arrays.fill(k,(byte)0);}
    }
    synchronized void clear(){closed=true;for(byte[] k:keys.values())Arrays.fill(k,(byte)0);keys.clear();}
    private static String encode(byte[] bytes){
        StringBuilder result=new StringBuilder((bytes.length+2)/3*4);
        for(int i=0;i<bytes.length;i+=3){
            int a=bytes[i]&255,b=i+1<bytes.length?bytes[i+1]&255:0,c=i+2<bytes.length?bytes[i+2]&255:0,v=(a<<16)|(b<<8)|c;
            result.append(B64[v>>>18]).append(B64[(v>>>12)&63]).append(i+1<bytes.length?B64[(v>>>6)&63]:'=').append(i+2<bytes.length?B64[v&63]:'=');
        }return result.toString();
    }
    private static int sextet(char c){if(c>='A'&&c<='Z')return c-'A';if(c>='a'&&c<='z')return c-'a'+26;if(c>='0'&&c<='9')return c-'0'+52;if(c=='+')return 62;if(c=='/')return 63;throw new IllegalArgumentException("Invalid base64");}
    private static byte[] decode(String input){
        int n=input.length();if(n==0||n%4!=0)throw new IllegalArgumentException("Invalid base64");
        int padding=(input.charAt(n-1)=='='?1:0)+(input.charAt(n-2)=='='?1:0);
        byte[] out=new byte[(n/4)*3-padding];int offset=0;
        for(int i=0;i<n;i+=4){char c=input.charAt(i+2),d=input.charAt(i+3);
            if((c=='='||d=='=')&&i+4!=n||c=='='&&d!='=')throw new IllegalArgumentException("Invalid base64 padding");
            int a=sextet(input.charAt(i)),b=sextet(input.charAt(i+1)),cc=c=='='?0:sextet(c),dd=d=='='?0:sextet(d);
            if(c=='='&&(b&15)!=0||d=='='&&c!='='&&(cc&3)!=0)throw new IllegalArgumentException("Noncanonical base64");
            int v=(a<<18)|(b<<12)|(cc<<6)|dd;
            if(offset<out.length)out[offset++]=(byte)(v>>>16);
            if(offset<out.length)out[offset++]=(byte)(v>>>8);
            if(offset<out.length)out[offset++]=(byte)v;
        }return out;
    }
}
