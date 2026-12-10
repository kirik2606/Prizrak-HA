package ru.rak.ha;

import java.net.URI;
import java.net.InetAddress;
import java.net.Inet6Address;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.UUID;

/** RAK HA Integration 2.0.0 HTTPS wire constants and fail-closed input checks. */
final class RakApiWire {
    static final String PATH = "/api/rak_ha/v2/";
    static final int MAX_REQUEST = 8192, MAX_RESPONSE = 65536, MAX_REQUESTS = 64;
    static final String PAIR_TRANSCRIPT = "RAK-HA-pairing-lab-v1";
    static final String AUTH_TRANSCRIPT = "RAK-HA-auth-lab-v1";

    private RakApiWire() {}

    static String origin(String value, boolean external) {
        if (value == null || value.length() > 2048 || value.isEmpty()) throw invalid();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 32 || c >= 127 || "\\?#%".indexOf(c) >= 0) throw invalid();
        }
        if (!value.startsWith("https://")) throw invalid();
        final URI uri;
        try { uri = URI.create(value); } catch (IllegalArgumentException e) { throw invalid(); }
        String authority = uri.getRawAuthority(), host = uri.getHost(), path = uri.getRawPath();
        if (authority == null || host == null || uri.getRawUserInfo() != null
                || !(path.isEmpty() || "/".equals(path)) || uri.getRawQuery() != null
                || uri.getRawFragment() != null || authority.endsWith(":")
                || uri.getPort() < -1 || uri.getPort() == 0 || uri.getPort() > 65535) throw invalid();
        if (authority.startsWith("[")) {
            if (!authority.matches("\\[[0-9A-Fa-f:.]+\\](?::[0-9]+)?")) throw invalid();
            // java.net.URI validates bracketed IPv6 syntax. No DNS lookup here.
        } else {
            if (!authority.matches("[A-Za-z0-9.-]+(?::[0-9]+)?") || host.length() > 253) throw invalid();
            if (host.matches("[0-9.]+")) {
                String[] parts = host.split("\\.", -1);
                if (parts.length != 4) throw invalid();
                for (String part : parts) {
                    if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) throw invalid();
                }
            } else {
                if (host.matches("0[xX][0-9a-fA-F]+") || host.matches(".*\\.[0-9]+")) throw invalid();
                for (String label : host.split("\\.", -1))
                    if (!label.matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")) throw invalid();
            }
        }
        return uri.getScheme() + "://" + authority;
    }

    static String qrLocalOrigin(String value) throws Exception {
        String checked=origin(value,false);
        URI uri=URI.create(checked);
        if(uri.getPort()<1||!uri.getHost().matches("[0-9.]+"))throw invalid();
        InetAddress ip=InetAddress.getByName(uri.getHost());
        if(!localAddress(ip)||ip.isLoopbackAddress())throw invalid();
        return checked;
    }

    static String endpoint(String address, boolean external, String operation) {
        if(operation==null||!operation.matches("[a-z]+(?:[._][a-z]+)*"))throw invalid();
        return origin(address,external)+PATH+operation;
    }

    // Local origins must resolve only to private addresses allowed by the server.
    static boolean localAddress(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int a = bytes[0] & 255, b = bytes[1] & 255;
            return a == 10 || a == 127 || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168);
        }
        return address instanceof Inet6Address && (address.isLoopbackAddress() || ((bytes[0] & 254) == 252));
    }

    static String uuid(String value) {
        if (value == null || !value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                || !UUID.fromString(value).toString().equals(value)) throw invalid();
        return value;
    }

    static String b64(byte[] value) { return Base64.getUrlEncoder().withoutPadding().encodeToString(value); }

    static byte[] decode(String value, int max) {
        if (value == null || value.length() > ((max + 2) / 3) * 4 || !value.matches("[A-Za-z0-9_-]+")) throw invalid();
        byte[] raw = Base64.getUrlDecoder().decode(value);
        if (raw.length == 0 || raw.length > max || !b64(raw).equals(value)) throw invalid();
        return raw;
    }

    static byte[] spki(String value) throws GeneralSecurityException {
        byte[] raw = decode(value, 256);
        java.security.PublicKey parsed = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(raw));
        if (!(parsed instanceof ECPublicKey) || !MessageDigest.isEqual(raw, parsed.getEncoded()))
            throw new GeneralSecurityException("Invalid server key");
        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec expected = parameters.getParameterSpec(ECParameterSpec.class);
        ECParameterSpec actual = ((ECPublicKey) parsed).getParams();
        if (!expected.getCurve().equals(actual.getCurve()) || !expected.getGenerator().equals(actual.getGenerator())
                || !expected.getOrder().equals(actual.getOrder()) || expected.getCofactor() != actual.getCofactor())
            throw new GeneralSecurityException("Invalid server curve");
        return raw;
    }

    static String nonce(String value) {
        if (decode(value, 32).length != 32) throw invalid();
        return value;
    }

    // The server intentionally retains the original signature transcript labels; fields are fixed ASCII labels, canonical UUIDs and base64url.
    // No JSON escaping or locale-dependent representation is allowed.
    static byte[] transcript(String... fields) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < fields.length; i++) {
            String field = fields[i];
            if (field == null || !field.matches("[A-Za-z0-9_-]+")) throw invalid();
            if (i > 0) text.append(',');
            text.append('"').append(field).append('"');
        }
        return text.append(']').toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }

    static int responseSize(int value) {
        if (value < 1 || value > MAX_RESPONSE) throw invalid();
        return value;
    }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid RAK HA HTTPS data"); }
}
