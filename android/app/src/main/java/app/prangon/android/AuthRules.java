package app.prangon.android;
import java.util.Calendar;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.Date;
/** Match current Prangon signup rules; server Auth remains authoritative. */
final class AuthRules {
    static String email(String raw){String v=raw==null?"":raw.trim();if(v.length()>254||!v.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw new IllegalArgumentException("Enter a valid email address.");return v;}
    static void password(String v){if(v==null||v.length()<8||v.length()>128||!v.matches("(?s).*[A-Z].*")||!v.matches("(?s).*[a-z].*")||!v.matches("(?s).*[0-9].*")||!v.matches("(?s).*[^A-Za-z0-9].*"))throw new IllegalArgumentException("Use 8–128 characters, uppercase, lowercase, a number and a special character.");}
    static String username(String v){String u=v==null?"":v.trim();if(!u.matches("[A-Za-z0-9_]{3,30}"))throw new IllegalArgumentException("Username must be 3–30 letters, numbers or underscores.");return u;}
    static String displayName(String v){String n=v==null?"":v.trim();if(n.isEmpty()||n.length()>60)throw new IllegalArgumentException("Enter a display name, up to 60 characters.");return n;}
    static String birthDate(String raw){try{if(raw==null||!raw.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new Exception();SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd",Locale.US);fmt.setLenient(false);Date dob=fmt.parse(raw);Calendar max=Calendar.getInstance();max.add(Calendar.YEAR,-13);Calendar min=Calendar.getInstance();min.add(Calendar.YEAR,-120);if(dob==null||dob.after(max.getTime())||dob.before(min.getTime()))throw new Exception();return raw;}catch(Exception e){throw new IllegalArgumentException("Choose a valid date of birth. You must be at least 13.");}}
}
