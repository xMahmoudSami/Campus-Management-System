package com.university.server.dao;
import javax.crypto.SecretKeyFactory;import javax.crypto.spec.PBEKeySpec;import java.security.SecureRandom;import java.util.Base64;
final class PasswordHasher {
 private static final int ROUNDS=160_000;private PasswordHasher(){}
 static String hash(String password){try{byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);byte[] key=derive(password,salt,ROUNDS);return "{PBKDF2}"+ROUNDS+"$"+Base64.getEncoder().withoutPadding().encodeToString(salt)+"$"+Base64.getEncoder().withoutPadding().encodeToString(key);}catch(Exception e){throw new IllegalStateException(e);}}
 static boolean verify(String password,String encoded){try{if(encoded.startsWith("{PBKDF2}")){String[] p=encoded.substring(8).split("\\$");if(p.length!=3)return false;return java.security.MessageDigest.isEqual(derive(password,Base64.getDecoder().decode(p[1]),Integer.parseInt(p[0])),Base64.getDecoder().decode(p[2]));}if(encoded.startsWith("$2")){Class<?> bcrypt=Class.forName("org.mindrot.jbcrypt.BCrypt");return (boolean)bcrypt.getMethod("checkpw",String.class,String.class).invoke(null,password,encoded);}return false;}catch(Exception e){return false;}}
 private static byte[] derive(String p,byte[] s,int rounds)throws Exception{PBEKeySpec spec=new PBEKeySpec(p.toCharArray(),s,rounds,256);try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}finally{spec.clearPassword();}}
}
