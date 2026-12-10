package ru.rak.ha;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Disposable emulator only. Calls the actual application classes, never a vehicle. */
public final class RakApiProbe extends Instrumentation {
    private Bundle args;
    private static final String LOOPBACK = "http://127.0.0.1:8123";
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments;
        start();
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError("Synthetic Android assertion");
    }

    // Inspect only the redacted journal; never print event payloads in CI.
    private static JSONArray diagnosticEvents(Context context) throws Exception {
        return new JSONObject(new String(RakConnectionLog.export(context),
                StandardCharsets.UTF_8)).getJSONArray("events");
    }

    private static boolean event(JSONArray events, String route, String stage, String code) throws Exception {
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.getJSONObject(i);
            if (route.equals(e.optString("route")) && stage.equals(e.optString("stage"))
                    && code.equals(e.optString("code"))) return true;
        }
        return false;
    }

    private static boolean routeStarted(JSONArray events, String route) throws Exception {
        return event(events, route, "ROUTE", "START");
    }

    private static void authDenied(JSONArray events) throws Exception {
        require(event(events, "local", "AUTH_CHALLENGE", "FORBIDDEN")
                || event(events, "local", "AUTH_PROVE", "FORBIDDEN"));
        require(!routeStarted(events, "external"));
    }

    private static void checkedRoute(JSONArray events, String route) throws Exception {
        require(routeStarted(events, route));
        // Both fixture origins are numeric loopback addresses, so no DNS lookup is needed.
        require(event(events, route, "DNS", "SKIPPED"));
        require(event(events, route, "TCP", "OK"));
        require(event(events, route, "WEBSOCKET", "OK"));
        require(event(events, route, "INNER_TLS", "OK"));
        require(event(events, route, "SERVER_KEY", "OK"));
        require(event(events, route, "SERVER_INFO", "OK"));
        require(event(events, route, "AUTH_CHALLENGE", "OK"));
        require(event(events, route, "AUTH_PROVE", "OK"));
        require(event(events, route, "CAPABILITIES", "OK"));
        require(event(events, route, "OUTER_TLS", "external".equals(route) ? "OK" : "SKIPPED"));
    }

    private static void local(RakApiIdentity.Profile profile) {
        require(profile != null && LOOPBACK.equals(profile.local) && profile.external.isEmpty());
    }

    private RakApiIdentity.Invitation invitation() throws Exception {
        RakApiIdentity.Invitation qr = RakApiIdentity.Invitation.parse(
                new String(RakApiWire.decode(args.getString("qr"), 8192), StandardCharsets.UTF_8));
        require(LOOPBACK.equals(qr.local) && qr.external.isEmpty());
        return qr;
    }

    private void diagnosticUi(Context context) throws Exception {
        require(!RakApiProfiles.configured(SecureStorage.prefs(context)));
        require(AppUpdates.prefs(context).edit().putBoolean("auto_check",false)
                .putBoolean("auto_download",false).commit());
        require(SecureStorage.prefs(context).edit().putInt("legal_revision",LegalScreen.REVISION).commit());
        MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(context,MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        java.util.concurrent.CountDownLatch release=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean staleCallback=new java.util.concurrent.atomic.AtomicBoolean();
        android.app.Instrumentation.ActivityMonitor monitor=null;
        java.io.File file=new java.io.File(new java.io.File(context.getFilesDir(),"updates"),
                "synthetic-diagnostic-"+java.util.UUID.randomUUID()+".json");
        try {
            require(file.getParentFile().isDirectory()||file.getParentFile().mkdirs());
            require(file.createNewFile());
            runOnMainSync(()->{
                a.cloud.pause();
                a.cloud.pairing.show();
                RakPairingScreen screen=a.cloud.pairing;
                require(a.resumed&&!a.gate.locked&&"cloud_settings".equals(a.page));
                require((a.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0);
                screen.qrInput.setText("invalid-synthetic-qr");
                require(screen.qrPair.performClick());
                require(screen.qrInput.getText().length()==0);
                require(screen.qrStatus.getText().toString().contains("Недействительное"));
                require(screen.qrProgress.getVisibility()==android.view.View.GONE);
                require(!screen.busy.get());
            });
            // Verify the real ACTION_CREATE_DOCUMENT intent and content-URI writer,
            // without opening external storage or invoking a network request.
            RakConnectionLog.Trace trace=new RakConnectionLog.Trace(context,false);
            trace.begin(RakConnectionLog.Stage.DNS);
            trace.fail(new java.net.UnknownHostException("synthetic-private-ui"));
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(context,"ru.rak.ha.updates",file);
            android.content.IntentFilter filter=new android.content.IntentFilter(android.content.Intent.ACTION_CREATE_DOCUMENT);
            filter.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            filter.addDataType("application/json");
            monitor=addMonitor(filter,new android.app.Instrumentation.ActivityResult(
                    Activity.RESULT_OK,new android.content.Intent().setData(uri)),true);
            runOnMainSync(a::exportRakLogs);
            long until=android.os.SystemClock.elapsedRealtime()+10000;
            boolean exported=false;
            while(android.os.SystemClock.elapsedRealtime()<until){
                if(file.length()>0){
                    try{
                        String raw=new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
                        JSONArray events=new JSONObject(raw).getJSONArray("events");
                        exported=event(events,"local","DNS","FAILED")&&!raw.contains("synthetic-private-ui");
                    }catch(org.json.JSONException incomplete){}
                    if(exported)break;
                }
                Thread.sleep(100);
            }
            require(monitor.getHits()==1&&exported);
            removeMonitor(monitor);monitor=null;
            waitForIdleSync();
            // The common QR/address worker must show its loader synchronously and
            // discard completion after the settings screen is left.
            runOnMainSync(()->{
                RakPairingScreen screen=a.cloud.pairing;
                screen.work(screen.qrPair,g->{
                    if(!release.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException();
                },()->staleCallback.set(true),screen.qrStatus,screen.qrProgress,()->staleCallback.set(true));
                require(screen.busy.get()&&!screen.qrPair.isEnabled());
                require(screen.qrProgress.getVisibility()==android.view.View.VISIBLE);
                int generation=screen.generation;
                a.cloud.pause();
                a.settings();
                require(!screen.current(generation));
            });
            release.countDown();
            until=android.os.SystemClock.elapsedRealtime()+10000;
            while(a.cloud.pairing.busy.get()&&android.os.SystemClock.elapsedRealtime()<until)Thread.sleep(50);
            require(!a.cloud.pairing.busy.get());
            waitForIdleSync();
            runOnMainSync(()->{
                require(!staleCallback.get()&&"settings".equals(a.page));
                CloudScreen c=a.cloud;
                c.active=true;c.blocked=false;c.attempt=0;
                long[] expectedDelay={5000,15000,30000,60000,120000,120000};
                for(int n=1;n<=6;n++){
                    require(CloudScreen.rakRetryDelay(c.attempt)==expectedDelay[n-1]);
                    c.failed("synthetic network");
                    require(c.attempt==n&&c.ui.hasCallbacks(c.retry));
                }
                c.pause();
                require(!c.ui.hasCallbacks(c.retry));
                c.active=true;c.blocked=true;
                c.failed("synthetic security");
                require(!c.ui.hasCallbacks(c.retry));
                c.pause();
            });
            RakConnectionLog.clear(context);
            require(diagnosticEvents(context).length()==0);
        }finally{
            release.countDown();
            if(monitor!=null)removeMonitor(monitor);
            runOnMainSync(a::finish);
            waitForIdleSync();
            if(file.exists())file.delete();
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            String mode = args.getString("mode");
            require("1".equals(args.getString("isolated")));
            if ("offline_visual".equals(mode)) {
                new RakOfflineVisualProbe(this,context).run();
            } else if ("diagnostics".equals(mode)) {
                RakDiagnosticChecks.run(context);
                diagnosticUi(context);
            } else if ("sensor_types".equals(mode)) {
                RakSensorChecks.run();
            } else if ("sensor_contract".equals(mode)) {
                RakSensorChecks.server(context,args.getString("server"));
            } else if ("wrong_pin".equals(mode) || "wrong_server".equals(mode)) {
                RakConnectionLog.clear(context);
                boolean rejected = false;
                try { RakApiIdentity.pair(context, invitation()); }
                catch (RakApiTransport.ConnectFailure failure) {
                    rejected = failure.kind == RakApiTransport.Failure.SECURITY_OR_PROTOCOL;
                }
                require(rejected && !RakApiProfiles.awaitingApproval(SecureStorage.prefs(context))
                        && !RakApiProfiles.configured(SecureStorage.prefs(context)));
                JSONArray events = diagnosticEvents(context);
                require(event(events, "local", "wrong_pin".equals(mode) ? "SERVER_KEY" : "SERVER_INFO", "FAILED"));
                require(!event(events, "local", "PAIR_BEGIN", "START"));
                require(!routeStarted(events, "external"));
            } else if ("pair".equals(mode)) {
                RakConnectionLog.clear(context);
                android.content.SharedPreferences.Editor edit = SecureStorage.prefs(context).edit();
                SecureStorage.write(context, edit, SecureStorage.Kind.HA,
                        "synthetic-legacy-placeholder".getBytes(StandardCharsets.UTF_8));
                require(edit.commit());
                RakApiIdentity.Pending candidate = RakApiIdentity.pair(context, invitation());
                RakApiProfiles.savePending(context, candidate);
                require(SecureStorage.present(SecureStorage.prefs(context), SecureStorage.Kind.HA));
                require(!RakApiProfiles.configured(SecureStorage.prefs(context)));
                JSONArray events = diagnosticEvents(context);
                require(event(events, "local", "SERVER_INFO", "OK"));
                require(event(events, "local", "PAIR_BEGIN", "OK"));
                require(event(events, "local", "PAIR_PROVE", "OK"));
                result.putString("code", candidate.code);
                result.putString("client_id", candidate.profile.clientId);
            } else if ("before_approval".equals(mode)) {
                RakConnectionLog.clear(context);
                RakApiIdentity.Profile candidate = RakApiProfiles.pending(context);
                local(candidate);
                boolean rejected = false;
                try (RakApiSession ignored = RakApiSession.connect(context, candidate)) { }
                catch (RakApiTransport.Refused failure) { rejected = failure.forbidden; }
                require(rejected && RakApiProfiles.awaitingApproval(SecureStorage.prefs(context)));
                authDenied(diagnosticEvents(context));
            } else if ("read".equals(mode)) {
                RakApiIdentity.Profile candidate = RakApiProfiles.pending(context);
                local(candidate);
                try (RakApiSession session = RakApiSession.connect(context, candidate)) {
                    RakApiProfiles.promote(context, candidate, session);
                    require(!RakApiProfiles.awaitingApproval(SecureStorage.prefs(context)));
                    require(!SecureStorage.present(SecureStorage.prefs(context), SecureStorage.Kind.HA));
                    require(candidate.same(RakApiProfiles.active(context)));
                    require(SecureStorage.prefs(context).edit().putInt("legal_revision",LegalScreen.REVISION).commit());
                    require(RakApiVehicle.device(candidate).equals(SecureStorage.prefs(context).getString("cloud_device","")));
                    JSONObject speed = session.state().getJSONObject("fields").getJSONObject("speed");
                    require(speed.getDouble("value") == Double.parseDouble(args.getString("speed")));
                    require("unverified".equals(speed.getString("quality")) && speed.isNull("vehicle_measured_at"));
                    require(Double.parseDouble(RakApiVehicle.value("speed",speed))==Double.parseDouble(args.getString("speed")));
                    require("speed".equals(RakApiVehicle.field(RakApiVehicle.id("speed"))));
                    require("unknown".equals(RakApiVehicle.value("speed",new JSONObject().put("quality","invalid").put("value",10))));
                    require(session.location().getJSONObject("fields").has("latitude"));
                    require(session.subscribe("state").getJSONObject("fields").has("speed"));
                    session.events();
                    session.unsubscribe();
                    Instant end = Instant.now();
                    require(session.history("speed", end.minusSeconds(300), end).has("points"));
                }
                try (RakApiSession second = RakApiSession.connect(context, RakApiProfiles.active(context))) {
                    require(second.state().getJSONObject("fields").has("speed"));
                }
                WidgetTransport widgets=new WidgetTransport(context,RakApiVehicle.device(candidate));
                WidgetTransport.Snapshot widget=widgets.get(10000);
                require(Double.parseDouble(RakApiVehicle.value("speed",widget.fields.getJSONObject("speed")))==Double.parseDouble(args.getString("speed")));
                require(RakApiVehicle.permittedCommand(widget.capabilities,"start")&&!RakApiVehicle.permittedCommand(widget.capabilities,"guard_off"));
                com.google.zxing.common.BitMatrix matrix=new com.google.zxing.qrcode.QRCodeWriter().encode("synthetic-local-qr",com.google.zxing.BarcodeFormat.QR_CODE,240,240);
                byte[] pixels=new byte[240*240];
                for(int y=0;y<240;y++)for(int x=0;x<240;x++)pixels[y*240+x]=(byte)(matrix.get(x,y)?0:255);
                require("synthetic-local-qr".equals(RakQrScanner.decode(pixels,240,240)));
                String dense="synthetic-"+new String(new char[700]).replace('\0','x');
                com.google.zxing.common.BitMatrix large=new com.google.zxing.qrcode.QRCodeWriter().encode(dense,com.google.zxing.BarcodeFormat.QR_CODE,640,640);
                byte[] landscape=new byte[960*720];java.util.Arrays.fill(landscape,(byte)255);
                for(int y=0;y<640;y++)for(int x=0;x<640;x++)landscape[(y+40)*960+x+160]=(byte)(large.get(x,y)?0:255);
                require(dense.equals(RakQrScanner.decode(landscape,960,720)));
                for(int n=0;n<landscape.length;n++)landscape[n]=(byte)(255-(landscape[n]&255));
                require(dense.equals(RakQrScanner.decode(landscape,960,720)));
                require(java.util.Arrays.equals(RakQrScanner.fit(400,700,1080,1920),new int[]{394,700}));
                require(java.util.Arrays.equals(RakQrScanner.fit(700,400,1920,1080),new int[]{700,394}));
            } else if ("routes_prepare".equals(mode)) {
                RakApiIdentity.Profile original=RakApiProfiles.active(context);
                local(original);
                String external="https://127.0.0.1:8443";
                RakConnectionLog.clear(context);
                RakApiIdentity.Profile both=RakApiProfiles.editAddresses(context,LOOPBACK,external);
                require(both.same(RakApiProfiles.active(context))&&original.alias.equals(both.alias));
                JSONArray events = diagnosticEvents(context);
                checkedRoute(events, "local");
                checkedRoute(events, "external");
                // Even unchanged addresses must be checked, not silently accepted.
                RakConnectionLog.clear(context);
                require(both.same(RakApiProfiles.editAddresses(context, LOOPBACK, external)));
                events = diagnosticEvents(context);
                checkedRoute(events, "local");
                checkedRoute(events, "external");
                require(both.same(RakApiProfiles.active(context)));
                try(RakApiSession session=RakApiSession.connect(context,both)){
                    require(!session.external()&&session.state().getJSONObject("fields").has("speed"));
                }
                RakConnectionLog.clear(context);
                boolean refused=false;
                try { RakApiProfiles.editAddresses(context,"http://127.0.0.1:8444",external); }
                catch(RakApiProfiles.AddressFailure failure){refused=failure.result.contains("HTTP 503")&&failure.result.contains("Внешний: проверен");}
                require(refused&&both.same(RakApiProfiles.active(context)));
                events = diagnosticEvents(context);
                require(event(events, "local", "WEBSOCKET", "HTTP_STATUS"));
                checkedRoute(events, "external");
                require(!event(events, "local", "FALLBACK", "NETWORK_FALLBACK"));
                // A manual local check must not use the saved external route.
                RakConnectionLog.clear(context);
                refused=false;
                try { RakApiProfiles.checkAddress(context,both,"http://127.0.0.1:8444",false); }
                catch(RakApiTransport.ConnectFailure failure){
                    RakConnectionLog.Diagnostic d=RakConnectionLog.diagnostic(failure);
                    refused=failure.kind==RakApiTransport.Failure.ENDPOINT && d!=null
                            && d.stage==RakConnectionLog.Stage.WEBSOCKET && d.http==503;
                }
                require(refused && !routeStarted(diagnosticEvents(context), "external"));
                require(both.same(RakApiProfiles.active(context)));
                RakConnectionLog.clear(context);
                RakApiProfiles.checkAddress(context,both,external,true);
                events=diagnosticEvents(context);
                checkedRoute(events, "external");
                require(!routeStarted(events, "local") && both.same(RakApiProfiles.active(context)));
                RakConnectionLog.clear(context);
                refused=false;
                try(RakApiSession ignored=RakApiSession.connect(context,both.withAddresses("http://127.0.0.1:8444",external))){}
                catch(RakApiTransport.ConnectFailure failure){refused=failure.kind==RakApiTransport.Failure.ENDPOINT;}
                require(refused); // Never fall back on HTTP/API rejection even with a working external route.
                events=diagnosticEvents(context);
                require(event(events,"local","FALLBACK","DENIED") && !routeStarted(events,"external"));
                // Sign a different transcript with the real Keystore key. A valid DER signature
                // for the wrong connection nonce must never authorize this channel.
                try(RakApiTransport channel=RakApiTransport.open(LOOPBACK,false,both.serverId,both.spki)){
                    JSONObject challenge=channel.request("auth.challenge",new JSONObject().put("client_id",both.clientId));
                    String connection=RakApiWire.nonce(challenge.getString("connection_id"));
                    byte[] wrong=new byte[32];new java.security.SecureRandom().nextBytes(wrong);
                    String signature=RakApiIdentity.sign(context,both.alias,RakApiWire.transcript(RakApiWire.AUTH_TRANSCRIPT,
                            both.serverId,both.clientId,connection,RakApiWire.b64(wrong)));
                    refused=false;
                    try{channel.request("auth.prove",new JSONObject().put("signature",signature));}
                    catch(RakApiTransport.Refused failure){refused=failure.forbidden;}
                    require(refused);
                }
            } else if ("routes_external".equals(mode)) {
                RakConnectionLog.clear(context);
                RakApiIdentity.Profile both=RakApiProfiles.active(context);
                require(LOOPBACK.equals(both.local)&&"https://127.0.0.1:8443".equals(both.external));
                try(RakApiSession session=RakApiSession.connect(context,both)){
                    require(session.external()&&session.state().getJSONObject("fields").has("speed"));
                    require(session.subscribe("state").getJSONObject("fields").has("speed"));
                }
                require(both.same(RakApiProfiles.active(context)));
                JSONArray events=diagnosticEvents(context);
                require(event(events,"local","FALLBACK","NETWORK_FALLBACK"));
                require(event(events,"external","AUTH_PROVE","OK"));
            } else if ("routes_restore".equals(mode)) {
                RakApiIdentity.Profile both=RakApiProfiles.active(context);
                try(RakApiSession session=RakApiSession.connect(context,both)){
                    require(!session.external()&&session.state().getJSONObject("fields").has("speed"));
                }
                local(RakApiProfiles.editAddresses(context,LOOPBACK,""));
            } else if ("presentation".equals(mode) || "restricted_presentation".equals(mode)) {
                new RakPresentationProbe(this,context).run("restricted_presentation".equals(mode));
            } else if ("command".equals(mode)) {
                RakApiIdentity.Profile profile = RakApiProfiles.active(context);
                local(profile);
                try (RakApiSession session = RakApiSession.connect(context, profile)) {
                    require(session.commandCheck("start").getBoolean("available"));
                    boolean refused = false;
                    try { session.prepareConfirmedCommand("start", false); }
                    catch (IllegalArgumentException expected) { refused = true; }
                    require(refused);
                    RakApiSession.Offer offer = session.prepareConfirmedCommand("start", true);
                    JSONObject sent = session.executeConfirmedCommand(offer, true);
                    require("sent".equals(sent.getString("status")));
                    require("sent".equals(session.commandStatus("start", sent.getString("attempt_id")).getString("status")));
                    refused = false;
                    try { session.executeConfirmedCommand(offer, true); }
                    catch (IllegalStateException expected) { refused = true; }
                    require(refused);
                    try (RakApiSession second = RakApiSession.connect(context, profile)) {
                        refused = false;
                        try { second.executeConfirmedCommand(offer, true); }
                        catch (IllegalStateException expected) { refused = true; }
                        require(refused);
                    }
                }
            } else if ("dynamic_restricted".equals(mode)) {
                RakDynamicScenarioChecks.restricted(context);
            } else if ("dynamic_wire".equals(mode)) {
                RakDynamicScenarioChecks.wire(context);
            } else if ("dynamic_ui".equals(mode)) {
                RakDynamicScenarioChecks.ui(this,context);
            } else if ("schema_mode".equals(mode)) {
                try(RakApiSession s=RakApiSession.connect(context,RakApiProfiles.active(context))){
                    require(RakScenarioSchema.mode(s.capabilities())==(java.util.Arrays.asList("1.0.0","1.0.1","1.0.2","1.0.3").contains(args.getString("server"))?RakScenarioSchema.LEGACY:RakScenarioSchema.DYNAMIC));
                }
            } else if ("scenarios".equals(mode)) {
                RakApiIdentity.Profile profile = RakApiProfiles.active(context);
                local(profile);
                try (RakApiSession session = RakApiSession.connect(context, profile)) {
                    require(session.capabilities().getBoolean("scenario_management_available"));
                    require(session.scenarios().getJSONArray("scenarios").length() == 0);
                    // No autonomous grant is issued by the harness. Even an enabled test rule cannot send.
                    JSONObject spec = new JSONObject().put("name", "Synthetic Android scenario")
                            .put("trigger", new JSONObject().put("type", "time").put("at", "12:34")
                                    .put("weekdays", new JSONArray().put(0)))
                            .put("conditions", JSONObject.NULL).put("action", "start");
                    JSONObject invalid = new JSONObject(spec.toString()).put("conditions", new JSONObject()
                            .put("field", "rpm").put("operator", "eq").put("value", 0));
                    boolean rejected = false;
                    try { session.createScenario(invalid, true); }
                    catch (IllegalArgumentException expected) { rejected = true; }
                    require(rejected && session.scenarios().getJSONArray("scenarios").length() == 0);
                    JSONObject created = session.createScenario(spec, true);
                    String id = created.getString("scenario_id");
                    require(!created.getBoolean("enabled"));
                    require(session.scenario(id).getBoolean("supported"));
                    JSONObject copied = session.copyScenario(id, "Synthetic copy", true);
                    String copy = copied.getString("scenario_id");
                    require(!copy.equals(id) && !copied.getBoolean("enabled"));
                    session.deleteScenario(copy, true);
                    require(session.setScenarioEnabled(id, true, true).getBoolean("enabled"));
                    require(!session.setScenarioEnabled(id, false, true).getBoolean("enabled"));
                    session.deleteScenario(id, true);
                    require(session.scenarios().getJSONArray("scenarios").length() == 0);
                    session.scenarioResults("");
                }
            } else if ("native_stop_seed".equals(mode)) {
                RakApiIdentity.Profile profile=RakApiProfiles.active(context);
                local(profile);
                try(RakApiSession session=RakApiSession.connect(context,profile)){
                    JSONObject spec=new JSONObject().put("name","Synthetic stop rule")
                        .put("trigger",new JSONObject().put("type","time").put("at","12:34").put("weekdays",new JSONArray().put(0)))
                        .put("conditions",new JSONObject().put("group","or").put("children",new JSONArray()
                            .put(new JSONObject().put("field","ignition").put("operator","eq").put("value",false))
                            .put(new JSONObject().put("field","connection").put("operator","eq").put("value",true))))
                        .put("action","stop");
                    JSONObject created=session.createScenario(spec,true);
                    require(!created.getBoolean("enabled"));
                    String id=created.getString("scenario_id");
                    require(session.scenario(id).getBoolean("supported"));
                    result.putString("scenario_id",id);
                }
            } else if ("native_stop_edited".equals(mode)) {
                RakApiIdentity.Profile profile=RakApiProfiles.active(context);
                local(profile);
                try(RakApiSession session=RakApiSession.connect(context,profile)){
                    String id=RakApiWire.uuid(args.getString("scenario_id"));
                    JSONObject observed=session.scenario(id);
                    require(observed.getBoolean("supported")&&!observed.getBoolean("enabled"));
                    JSONObject spec=observed.getJSONObject("spec");
                    require("Synthetic HA edit".equals(spec.getString("name")));
                    require("stop".equals(spec.getString("action"))&&"13:45".equals(spec.getJSONObject("trigger").getString("at")));
                    require("or".equals(spec.getJSONObject("conditions").getString("group")));
                    session.deleteScenario(id,true);
                    require(session.scenarios().getJSONArray("scenarios").length()==0);
                }
            } else if ("revoked".equals(mode)) {
                RakConnectionLog.clear(context);
                RakApiIdentity.Profile profile = RakApiProfiles.active(context);
                local(profile);
                boolean refused = false;
                try (RakApiSession ignored = RakApiSession.connect(context,
                        profile.withAddresses(LOOPBACK,"https://127.0.0.1:8443"))) { }
                catch (RakApiTransport.Refused failure) { refused = failure.forbidden; }
                require(refused);
                authDenied(diagnosticEvents(context));
                require(profile.same(RakApiProfiles.active(context)));
            } else throw new IllegalArgumentException("Invalid isolated mode");
            result.putString("probe", "PASS");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            // No arguments, invitations, URLs, credentials or response payloads in output.
            String failureCode = failure.getClass().getSimpleName();
            // Report only a synthetic assertion's source line, never its message or arguments.
            if (failure instanceof AssertionError) {
                for (StackTraceElement frame : failure.getStackTrace()) {
                    if (RakApiProbe.class.getName().equals(frame.getClassName())
                            && !"require".equals(frame.getMethodName())) {
                        failureCode += "_L" + frame.getLineNumber();
                        break;
                    }
                }
            }
            result.putString("probe", failureCode);
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
