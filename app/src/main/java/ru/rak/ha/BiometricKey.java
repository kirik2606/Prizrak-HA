package ru.rak.ha;
import android.app.Activity;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.security.keystore.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;

/** Per-operation Android Keystore biometric proof. Provision only after an authorized PIN flow. */
final class BiometricKey {
 private static final String ALIAS="rak_app_biometric_v2";
 private BiometricKey(){}
 static SecretKey generate(boolean strong)throws Exception{
  if(Build.VERSION.SDK_INT<30)throw new GeneralSecurityException("Biometric class unavailable");
  KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore");
  gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN).setKeySize(256).setDigests(KeyProperties.DIGEST_SHA256).setUserAuthenticationRequired(true).setUserAuthenticationParameters(0,KeyProperties.AUTH_BIOMETRIC_STRONG).setInvalidatedByBiometricEnrollment(true).setIsStrongBoxBacked(strong).build());return gen.generateKey();
 }
 static synchronized void provision(Activity a)throws Exception{
  if(!AppGate.strongBiometric(a))throw new GeneralSecurityException("Biometric unavailable");
  // Existing valid enrollment is preserved. Invalidated or absent keys require the already verified PIN.
  try{operation();return;}catch(Exception ignored){}
  SecureStorage.store().deleteEntry(ALIAS);
  if(a.getPackageManager().hasSystemFeature("android.hardware.strongbox_keystore"))try{generate(true);return;}catch(StrongBoxUnavailableException ignored){}
  generate(false);
 }
 static synchronized BiometricPrompt.CryptoObject operation()throws Exception{
  Mac mac=Mac.getInstance("HmacSHA256");mac.init(SecureStorage.existing(ALIAS));return new BiometricPrompt.CryptoObject(mac);
 }
 static boolean verify(BiometricPrompt.AuthenticationResult result){
  byte[] challenge=new byte[32],proof=null;try{new SecureRandom().nextBytes(challenge);if(result.getCryptoObject()==null||result.getCryptoObject().getMac()==null)return false;proof=result.getCryptoObject().getMac().doFinal(challenge);return proof.length==32;}catch(Exception e){return false;}finally{Arrays.fill(challenge,(byte)0);if(proof!=null)Arrays.fill(proof,(byte)0);}
 }
 static synchronized void delete(){try{SecureStorage.store().deleteEntry(ALIAS);}catch(Exception ignored){}}
}
