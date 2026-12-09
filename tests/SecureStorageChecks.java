package ru.rak.ha;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
public final class SecureStorageChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static byte[] decode(SecretKeySpec key,byte[] nonce,byte[] encrypted,String purpose,boolean bound)throws Exception{
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,nonce));c.updateAAD(SecretEnvelope.aad(purpose,bound));return c.doFinal(encrypted);
 }
 static void rejected(SecretKeySpec key,byte[] nonce,byte[] encrypted,String purpose,boolean bound)throws Exception{
  try{decode(key,nonce,encrypted,purpose,bound);throw new AssertionError("Unexpected successful decryption");}catch(AEADBadTagException expected){}
 }
 public static void main(String[] args)throws Exception{
  check(!SecretEnvelope.modern("legacy")&&SecretEnvelope.modern("v2:fixture")&&SecretEnvelope.bound("v3:fixture"));
  check(SecretEnvelope.target(false,true,false)&&SecretEnvelope.target(true,false,false)&&!SecretEnvelope.target(true,true,true)&&!SecretEnvelope.target(false,false,false));
  Set<String> aliases=new HashSet<>();for(String p:new String[]{"ha","tecel","sms"})for(boolean bound:new boolean[]{false,true})check(aliases.add(SecretEnvelope.alias(p,bound)));
  SecretKeySpec key=new SecretKeySpec(new byte[32],"AES");byte[] sample={11,12,13,14};Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);c.updateAAD(SecretEnvelope.aad("ha",true));byte[] encrypted=c.doFinal(sample),nonce=c.getIV();
  check(Arrays.equals(sample,decode(key,nonce,encrypted,"ha",true)));
  rejected(key,nonce,encrypted,"tecel",true);rejected(key,nonce,encrypted,"sms",true);rejected(key,nonce,encrypted,"ha",false);
  encrypted[0]^=1;rejected(key,nonce,encrypted,"ha",true);
  System.out.println("Secure storage policy and authenticated-encryption checks passed");
 }
}
