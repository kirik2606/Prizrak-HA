package ru.rak.ha;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;

public final class RakApiWireChecks {
    private interface Checked { void run() throws Exception; }
    private static void require(boolean value) {
        if (!value) throw new AssertionError("RAK HTTPS API v2 check failed");
    }
    private static void reject(Checked work) throws Exception {
        try { work.run(); } catch (IllegalArgumentException | java.security.GeneralSecurityException expected) { return; }
        throw new AssertionError("Accepted invalid input");
    }
    public static void main(String[] args) throws Exception {
        require(RakApiWire.endpoint("https://192.168.1.1:49152/",false,"server.info").equals("https://192.168.1.1:49152/api/rak_ha/v2/server.info"));
        require(RakApiWire.endpoint("https://example.test",true,"session").equals("https://example.test/api/rak_ha/v2/session"));
        require(RakApiWire.origin("https://[::1]:49152",false).equals("https://[::1]:49152"));
        reject(()->RakApiWire.endpoint("https://example.test",true,"../session"));
        reject(()->RakApiWire.origin("http://192.168.1.1:8123",false));
        for (String value : new String[]{"http://user:pass@host", "http://host/path", "http://host?q=x",
                "http://host#fragment", "http://host:", "http://host:0", "http://host:65536",
                "http://127.1", "http://2130706433", "http://0177.0.0.1", "http://0x7f000001",
                "http://host.", "http://host%2e", "http://a\\b", "http://host\n", "https://[::1%25eth0]"})
            reject(() -> RakApiWire.origin(value, false));
        reject(() -> RakApiWire.origin("http://example.test", true));
        for (String address : new String[]{"10.0.0.1", "172.16.0.1", "172.31.0.1", "192.168.1.1", "127.0.0.1", "::1", "fd00::1"})
            require(RakApiWire.localAddress(InetAddress.getByName(address)));
        for (String address : new String[]{"0.0.0.0", "169.254.1.1", "172.32.0.1", "192.0.2.1", "2001:db8::1", "fe80::1"})
            require(!RakApiWire.localAddress(InetAddress.getByName(address)));
        String id = "12345678-1234-1234-1234-123456789abc";
        require(RakApiWire.uuid(id).equals(id));
        reject(() -> RakApiWire.uuid(id.toUpperCase(java.util.Locale.ROOT)));
        reject(() -> RakApiWire.uuid("1-1-1-1-1"));
        String nonce = RakApiWire.b64(new byte[32]);
        require(RakApiWire.nonce(nonce).equals(nonce));
        reject(() -> RakApiWire.nonce(nonce + "="));
        reject(() -> RakApiWire.nonce("AA"));
        require(new String(RakApiWire.transcript(RakApiWire.AUTH_TRANSCRIPT, id, id, nonce, nonce), StandardCharsets.US_ASCII)
                .equals("[\"RAK-HA-auth-lab-v1\",\"" + id + "\",\"" + id + "\",\"" + nonce + "\",\"" + nonce + "\"]"));
        reject(() -> RakApiWire.transcript("bad\"field"));
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        byte[] key = generator.generateKeyPair().getPublic().getEncoded();
        require(java.util.Arrays.equals(key, RakApiWire.spki(RakApiWire.b64(key))));
        generator.initialize(new ECGenParameterSpec("secp384r1"));
        String other = RakApiWire.b64(generator.generateKeyPair().getPublic().getEncoded());
        reject(() -> RakApiWire.spki(other));
        reject(() -> RakApiWire.spki("AA"));
        require(RakApiWire.responseSize(65536) == 65536);
        reject(() -> RakApiWire.responseSize(0));
        reject(() -> RakApiWire.responseSize(65537));
        reject(() -> RakApiWire.responseSize(-1));
        System.out.println("RAK HTTPS API v2 wire checks passed");
    }
}
