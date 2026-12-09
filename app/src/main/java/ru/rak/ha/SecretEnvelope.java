package ru.rak.ha;
import java.nio.charset.StandardCharsets;
/** Pure policy and domain separation, shared by Android storage and host tests. */
final class SecretEnvelope {
 private SecretEnvelope(){}
 static boolean bound(String value){return value.startsWith("v3:");}
 static boolean modern(String value){return bound(value)||value.startsWith("v2:");}
 static boolean target(boolean protectedMode,boolean wasBound,boolean explicitDowngrade){return !explicitDowngrade&&(protectedMode||wasBound);}
 static String alias(String purpose,boolean bound){return "rak_secret_"+purpose+(bound?"_auth_v3":"_v2");}
 static byte[] aad(String purpose,boolean bound){return ("ru.rak.ha/secret/"+purpose+"/"+(bound?"3":"2")).getBytes(StandardCharsets.UTF_8);}
}
