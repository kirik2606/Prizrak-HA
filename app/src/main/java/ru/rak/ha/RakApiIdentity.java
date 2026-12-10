package ru.rak.ha;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import android.security.keystore.UserNotAuthenticatedException;
import org.json.JSONObject;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Device signing identity; never exports or silently replaces a paired private key. */
final class RakApiIdentity {
    // Persistent namespace intentionally unchanged to retain installed device keys.
    private static final String PREFIX = "rak_api_v1_sign_";

    private RakApiIdentity() {}

    static final class Profile {
        final String serverId, spki, local, external, clientId, alias;

        Profile(String serverId,String spki,String local,String external,String clientId,String alias)throws Exception{
            this(serverId,spki,local,external,clientId,alias,false);
        }
        private Profile(String serverId, String spki, String local, String external, String clientId, String alias,boolean stored) throws Exception {
            this.serverId = RakApiWire.uuid(serverId);
            RakApiWire.spki(spki);
            this.spki = spki;
            this.local = local.isEmpty() ? "" : RakApiWire.origin(local, false);
            this.external = external.isEmpty() ? "" : RakApiWire.origin(external, true);
            if (!stored && this.local.isEmpty() && this.external.isEmpty()) throw new IllegalArgumentException("No RAK HA address");
            this.clientId = RakApiWire.uuid(clientId);
            checkAlias(alias);
            this.alias = alias;
        }

        JSONObject json() throws Exception {
            return new JSONObject().put("profile_version",2).put("server_id", serverId).put("server_public_key", spki)
                    .put("local_url", local).put("external_url", external).put("client_id", clientId).put("key_alias", alias);
        }

        static Profile parse(JSONObject json) throws Exception {
            boolean migrated=json.length()==6&&!json.has("profile_version");
            if(!migrated&&(json.length()!=7||!(json.opt("profile_version") instanceof Integer)||json.getInt("profile_version")!=2))throw new IllegalArgumentException("Invalid RAK HA profile");
            // Migrate only the stored address representation, not the device key or server grant.
            // An obsolete HTTP origin cannot be used for any network request.
            String local=string(json,"local_url"),external=string(json,"external_url");
            if(migrated)local="";
            return new Profile(string(json,"server_id"),string(json,"server_public_key"),local,external,string(json,"client_id"),string(json,"key_alias"),true);
        }

        Profile withAddresses(String local, String external) throws Exception {
            return new Profile(serverId, spki, local, external, clientId, alias);
        }

        boolean same(Profile other) {
            return other != null && serverId.equals(other.serverId) && spki.equals(other.spki)
                    && local.equals(other.local) && external.equals(other.external)
                    && clientId.equals(other.clientId) && alias.equals(other.alias);
        }
    }

    /** Ephemeral invitation. Never write it to preferences, saved state or logs. */
    static final class Invitation {
        final String serverId, spki, local, external, invitationId;
        final Instant expires;
        private String secret;

        private Invitation(JSONObject json) throws Exception {
            if (json.length() != 8 || !(json.opt("pairing_version") instanceof Integer)
                    || json.getInt("pairing_version") != 2) throw new IllegalArgumentException("Unsupported QR version");
            serverId = RakApiWire.uuid(string(json, "server_id"));
            spki = string(json, "server_public_key");
            RakApiWire.spki(spki);
            String localCandidate=string(json,"local_url");
            local=localCandidate.isEmpty()?"":RakApiWire.qrLocalOrigin(localCandidate);
            String candidate = string(json, "external_url");
            external = candidate.isEmpty() ? "" : RakApiWire.origin(candidate, true);
            if(local.isEmpty()&&external.isEmpty())throw new IllegalArgumentException("No HTTPS origin");
            invitationId = RakApiWire.uuid(string(json, "invitation_id"));
            expires = OffsetDateTime.parse(string(json, "expires_at")).toInstant();
            if (!expires.isAfter(Instant.now())) throw new IllegalArgumentException("QR expired");
            secret = RakApiWire.nonce(string(json, "invitation"));
        }

        static Invitation parse(String qr) throws Exception {
            if (qr == null || qr.length() > 8192) throw new IllegalArgumentException("Invalid QR");
            return new Invitation(new JSONObject(qr));
        }

        synchronized String consume() {
            if (secret == null || !expires.isAfter(Instant.now())) {
                secret = null;
                throw new IllegalStateException("QR used or expired");
            }
            String result = secret;
            secret = null;
            return result;
        }

        synchronized void discard() { secret = null; }
    }

    static final class Pending {
        final Profile profile;
        final String code; // UI-only; do not persist.
        Pending(Profile profile, String code) { this.profile = profile; this.code = code; }
    }

    static Pending pair(Context context, Invitation invitation) throws Exception {
        return pair(context,invitation,()->{});
    }
    static Pending pair(Context context,Invitation invitation,Runnable connected)throws Exception {
        String alias = null;
        boolean keep = false;
        try (RakApiTransport transport = RakApiTransport.openPreferred(context,invitation.local, invitation.external,
                invitation.serverId, invitation.spki)) {
            connected.run();
            try {
            String secret = invitation.consume();
            alias = create(context);
            byte[] publicDer = publicKey(alias);
            transport.trace.begin(RakConnectionLog.Stage.PAIR_BEGIN);
            JSONObject begin = transport.request("pair.begin", new JSONObject()
                    .put("invitation_id", invitation.invitationId).put("invitation", secret)
                    .put("public_key", RakApiWire.b64(publicDer)));
            String challenge = RakApiWire.nonce(string(begin, "challenge"));
            String channel = RakApiWire.nonce(string(begin, "channel"));
            String digest = RakApiWire.b64(MessageDigest.getInstance("SHA-256").digest(publicDer));
            String signature = sign(context, alias, RakApiWire.transcript(RakApiWire.PAIR_TRANSCRIPT,
                    invitation.serverId, invitation.invitationId, challenge, channel, digest));
            transport.trace.ok();transport.trace.begin(RakConnectionLog.Stage.PAIR_PROVE);
            JSONObject proof = transport.request("pair.prove", new JSONObject()
                    .put("invitation_id", invitation.invitationId).put("signature", signature));
            String code = string(proof, "code");
            if (!Boolean.TRUE.equals(proof.opt("approval_required")) || !code.matches("[0-9]{6}"))
                throw new GeneralSecurityException("Invalid pairing response");
            Profile profile = new Profile(invitation.serverId, invitation.spki, invitation.local,
                    invitation.external, string(proof, "client_id"), alias);
            transport.trace.ok();keep = true;
            return new Pending(profile, code);
            }catch(Exception e){transport.trace.fail(e);transport.trace.attach(e);throw e;}
        } finally {
            invitation.discard();
            if (!keep && alias != null) delete(alias);
        }
    }

    private static String create(Context context) throws Exception {
        String alias = PREFIX + UUID.randomUUID();
        boolean bound = SecureStorage.protectedMode(context);
        if (bound && SecureStorage.deviceLocked(context)) throw new UserNotAuthenticatedException();
        try {
            if (context.getPackageManager().hasSystemFeature("android.hardware.strongbox_keystore")) {
                try { generate(alias, bound, true); }
                catch (StrongBoxUnavailableException e) {
                    delete(alias);
                    generate(alias, bound, false);
                }
            } else generate(alias, bound, false);
            publicKey(alias);
            return alias;
        } catch (Exception failure) {
            delete(alias);
            throw failure;
        }
    }

    private static void generate(String alias, boolean bound, boolean strongBox) throws Exception {
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).setIsStrongBoxBacked(strongBox)
                .setUserAuthenticationRequired(bound);
        if (bound) {
            if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(SecureStorage.AUTH_SECONDS,
                    KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL);
            else spec.setUserAuthenticationValidityDurationSeconds(SecureStorage.AUTH_SECONDS);
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC", "AndroidKeyStore");
        generator.initialize(spec.build());
        generator.generateKeyPair();
    }

    static String sign(Context context, String alias, byte[] transcript) throws Exception {
        checkAlias(alias);
        if (SecureStorage.protectedMode(context) && SecureStorage.deviceLocked(context)) throw new UserNotAuthenticatedException();
        Key key = SecureStorage.store().getKey(alias, null);
        if (!(key instanceof PrivateKey) || key.getEncoded() != null) throw new GeneralSecurityException("Missing device key");
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign((PrivateKey) key);
        signature.update(transcript);
        byte[] raw = signature.sign();
        if (raw.length < 1 || raw.length > 80) throw new GeneralSecurityException("Invalid ECDSA signature");
        return RakApiWire.b64(raw);
    }

    private static byte[] publicKey(String alias) throws Exception {
        checkAlias(alias);
        java.security.cert.Certificate certificate = SecureStorage.store().getCertificate(alias);
        if (certificate == null) throw new GeneralSecurityException("Missing device key");
        return RakApiWire.spki(RakApiWire.b64(certificate.getPublicKey().getEncoded()));
    }

    static void delete(String alias) {
        try {
            checkAlias(alias);
            KeyStore store = SecureStorage.store();
            store.deleteEntry(alias);
        } catch (Exception ignored) {
            // No fallback or reuse. A failed cleanup does not expose a credential.
        }
    }

    private static void checkAlias(String alias) {
        if (alias == null || !alias.startsWith(PREFIX)) throw new IllegalArgumentException("Invalid device key alias");
        RakApiWire.uuid(alias.substring(PREFIX.length()));
    }

    static String string(JSONObject object, String field) throws Exception {
        Object value = object.get(field);
        if (!(value instanceof String)) throw new GeneralSecurityException("Invalid RAK HA response field");
        return (String) value;
    }
}
