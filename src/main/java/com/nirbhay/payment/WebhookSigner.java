package com.nirbhay.payment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;

public final class WebhookSigner {
    private final byte[] secret;
    private final Clock clock;
    public WebhookSigner(byte[] secret, Clock clock) {
        if (secret == null || secret.length < 32) throw new IllegalArgumentException("Webhook secret requires at least 32 bytes");
        this.secret = secret.clone(); this.clock = clock;
    }
    public long now() { return clock.instant().getEpochSecond(); }
    public String sign(long timestamp, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret,"HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(rawBody));
        } catch (Exception e) { throw new IllegalStateException("Signing failed", e); }
    }
    public boolean verify(long timestamp, byte[] rawBody, String signature) {
        long now = now();
        if (signature == null || rawBody == null || timestamp < now - 300 || timestamp > now + 300) return false;
        try {
            return MessageDigest.isEqual(HexFormat.of().parseHex(sign(timestamp, rawBody)),HexFormat.of().parseHex(signature));
        } catch (IllegalArgumentException ex) { return false; }
    }
}
