package ru.rak.ha;

import okhttp3.RequestBody;
import org.json.JSONObject;
import java.util.Collections;
import java.util.Map;

/** OAuth token acquisition followed by account authentication.
 * Protocol reference: python-pandora-cas 0.0.16, MIT, account.py.
 * The owner approved using the same publicly distributed client configuration as the existing HA library.
 * This is not a claim of official manufacturer approval. Use own authorized accounts only.
 * The public upstream configuration is sent only to the provider OAuth endpoint.
 */
final class PandoraAuth {
 interface Transport { JSONObject post(String path,RequestBody body,Map<String,String> headers)throws Exception; }
 // Publicly distributed configuration of python-pandora-cas v0.0.16, account.py.
 private static final String UPSTREAM_AUTHORIZATION="Basic cGNvbm5lY3Q6SW5mXzRlUm05X2ZfaEhnVl9zNg==";
 private PandoraAuth(){}
 static String input(String value)throws DirectCloudApi.Failure{
  if(value==null||value.trim().isEmpty()||value.length()>4096||value.matches("(?s).*[\\p{Cntrl}].*"))
   throw new DirectCloudApi.Failure("Заполните данные авторизации Pandora",true,false);
  return value;
 }
 static JSONObject login(Transport transport,String username,String password)throws Exception{
  input(username);input(password);
  JSONObject issued=transport.post("oauth/token",RequestBody.create(null,new byte[0]),Collections.singletonMap("Authorization",UPSTREAM_AUTHORIZATION));
  String access=DirectCloudApi.secret(issued,"access_token");
  JSONObject account=transport.post("api/users/login",DirectCloudApi.form("login",username,"password",password,"lang","ru","v","3","utc_offset","0","access_token",access),Collections.emptyMap());
  String identity=DirectCloudApi.numericId(account.opt("user_id"));
  // Store the account token, not the client secret or the user's password.
  return DirectCloudModel.obj("provider",DirectCloudModel.PANDORA,"account",identity,"token",access);
 }
}
