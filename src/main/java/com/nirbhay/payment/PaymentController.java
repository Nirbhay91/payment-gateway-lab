package com.nirbhay.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api")
public class PaymentController {
    private final PaymentEngine engine = new PaymentEngine();
    private final WebhookSigner signer;
    private final ObjectMapper json;
    public PaymentController(ObjectMapper json) {
        this.json = json;
        String configured = System.getenv("DEMO_WEBHOOK_SECRET");
        byte[] secret;
        if (configured == null || configured.isBlank()) { secret = new byte[32]; new SecureRandom().nextBytes(secret); }
        else secret = configured.getBytes(StandardCharsets.UTF_8);
        signer = new WebhookSigner(secret,Clock.systemUTC());
    }
    record CreateRequest(String reference,long amount,String currency,String provider) {}
    record RefundRequest(long amount) {}
    record WebhookEvent(String eventId,String paymentId,String type) {}
    record SimulateRequest(String outcome) {}
    @GetMapping("/health")
    public Map<String,String> health() { return Map.of("status","UP","mode","MOCK_ONLY"); }
    @GetMapping("/payments")
    public PaymentEngine.Snapshot snapshot() { return engine.snapshot(); }
    @GetMapping("/payments/{id}")
    public PaymentEngine.Payment get(@PathVariable String id) { return engine.get(id); }
    @PostMapping("/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentEngine.Payment create(@RequestHeader("Idempotency-Key") String key,@RequestBody CreateRequest r) {
        return engine.create(r.reference(),r.amount(),r.currency(),r.provider(),key);
    }
    @PostMapping("/payments/{id}/simulate")
    public PaymentEngine.Payment simulate(@PathVariable String id,@RequestBody SimulateRequest r) throws Exception {
        if (!"success".equals(r.outcome()) && !"failure".equals(r.outcome())) throw new IllegalArgumentException("Outcome must be success or failure");
        WebhookEvent event = new WebhookEvent(PaymentEngine.id("evt"),id,"success".equals(r.outcome()) ? "payment.succeeded" : "payment.failed");
        byte[] body = json.writeValueAsBytes(event);
        long ts = signer.now();
        return receive(ts,signer.sign(ts,body),body);
    }
    @PostMapping("/webhooks/mock")
    public PaymentEngine.Payment webhook(@RequestHeader("X-Demo-Timestamp") long timestamp,@RequestHeader("X-Demo-Signature") String signature,
                                        @RequestBody byte[] rawBody) throws Exception {
        return receive(timestamp,signature,rawBody);
    }
    private PaymentEngine.Payment receive(long timestamp,String signature,byte[] rawBody) throws Exception {
        if (rawBody.length > 4096) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Webhook too large");
        if (!signer.verify(timestamp,rawBody,signature)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid or expired webhook signature");
        WebhookEvent e = json.readValue(rawBody,WebhookEvent.class);
        return engine.applyEvent(e.eventId(),e.paymentId(),e.type());
    }
    @PostMapping("/payments/{id}/refunds")
    public PaymentEngine.Payment refund(@PathVariable String id,@RequestHeader("Idempotency-Key") String key,@RequestBody RefundRequest r) {
        return engine.refund(id,r.amount(),key);
    }
    @DeleteMapping("/demo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset() { engine.reset(); }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String,String> invalid(IllegalArgumentException e) { return Map.of("message",e.getMessage()); }
    @ExceptionHandler(PaymentEngine.Conflict.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String,String> conflict(PaymentEngine.Conflict e) { return Map.of("message",e.getMessage()); }
    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String,String> missing(NoSuchElementException e) { return Map.of("message",e.getMessage()); }
}
