package ru.rak.ha;

import okhttp3.Credentials;
import okhttp3.RequestBody;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

/** OAuth token acquisition followed by account authentication.
 * Protocol reference: python-pandora-cas 0.0.16, MIT, account.py.
 * Client authorization must be supplied by an authorized application owner.
 * No third-party client secret is embedded and no token is sent to another host.
 */
final class PandoraAuth {
 interface Transport { JSONObject post(String path,RequestBody body,Map<String,String> headers)throws Exception; }
 private PandoraAuth(){}
 static String input(String value,boolean clientId)throws DirectCloudApi.Failure{
  if(value==null||value.trim().isEmpty()||value.length()>4096||value.matches("(?s).*[\\p{Cntrl}].*")||clientId&&value.contains(":"))
   throw new DirectCloudApi.Failure("Заполните данные авторизации Pandora",true,false);
  return value;
 }
 static JSONObject login(Transport transport,String username,String password,String clientId,String clientSecret)throws Exception{
  input(username,false);input(password,false);input(clientId,true);input(clientSecret,false);
  JSONObject issued=transport.post("oauth/token",RequestBody.create(null,new byte[0]),Collections.singletonMap("Authorization",Credentials.basic(clientId,clientSecret,StandardCharsets.UTF_8)));
  String access=DirectCloudApi.secret(issued,"access_token");
  JSONObject account=transport.post("api/users/login",DirectCloudApi.form("login",username,"password",password,"lang","ru","v","3","utc_offset","0","access_token",access),Collections.emptyMap());
  String identity=DirectCloudApi.numericId(account.opt("user_id"));
  // Store the account token, not the client secret or the user's password.
  return DirectCloudModel.obj("provider",DirectCloudModel.PANDORA,"account",identity,"token",access);
 }
}
