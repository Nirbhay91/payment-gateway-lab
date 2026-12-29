package com.nirbhay.payment;

import java.time.Instant;
import java.util.*;

public final class PaymentEngine {
    public enum Status { PENDING, SUCCEEDED, FAILED, PARTIALLY_REFUNDED, REFUNDED }
    public record Payment(String id, String reference, long amount, String currency, String provider,
                          Status status, long refunded, String createdAt) {}
    public record Event(String id, String type, String paymentId, String createdAt, String detail) {}
    public record Snapshot(List<Payment> payments, List<Event> events) {}
    private record Saved(String fingerprint, String paymentId) {}
    private final Map<String,Payment> payments = new LinkedHashMap<>();
    private final Map<String,Saved> keys = new HashMap<>();
    private final Map<String,String> eventIds = new HashMap<>();
    private final List<Event> events = new ArrayList<>();

    public synchronized Payment create(String reference, long amount, String currency, String provider, String key) {
        reference = checked(reference, "Reference", 100);
        currency = checked(currency, "Currency", 3).toUpperCase(Locale.ROOT);
        provider = checked(provider, "Provider", 15).toUpperCase(Locale.ROOT);
        if (!Set.of("INR","USD").contains(currency)) throw new IllegalArgumentException("Only INR and USD are supported");
        if (!Set.of("RAZORPAY","STRIPE").contains(provider)) throw new IllegalArgumentException("Choose a supported mock provider");
        if (amount < 100 || amount > 100_000_000) throw new IllegalArgumentException("Amount must be 100–100000000 minor units");
        key = "create:" + checked(key, "Idempotency key", 128);
        String fingerprint = reference + "|" + amount + "|" + currency + "|" + provider;
        Payment duplicate = prior(key, fingerprint);
        if (duplicate != null) return duplicate;
        Payment payment = new Payment(id("pay"), reference, amount, currency, provider, Status.PENDING, 0, now());
        payments.put(payment.id(), payment);
        keys.put(key, new Saved(fingerprint,payment.id()));
        log("payment.created",payment.id(),"Mock payment intent created");
        return payment;
    }

    public synchronized Payment applyEvent(String eventId, String paymentId, String type) {
        eventId = checked(eventId,"Event ID",128);
        paymentId = checked(paymentId,"Payment ID",128);
        type = checked(type,"Event type",64);
        String fingerprint = paymentId + "|" + type;
        Payment p = get(paymentId);
        String previous = eventIds.get(eventId);
        if (previous != null) {
            if (!previous.equals(fingerprint)) throw new Conflict("Event ID already used for a different payload");
            return p;
        }
        Status next = switch(type) {
            case "payment.succeeded" -> Status.SUCCEEDED;
            case "payment.failed" -> Status.FAILED;
            default -> throw new IllegalArgumentException("Unsupported webhook event type");
        };
        if (p.status() != Status.PENDING) throw new Conflict("Payment is no longer pending");
        Payment updated = new Payment(p.id(),p.reference(),p.amount(),p.currency(),p.provider(),next,p.refunded(),p.createdAt());
        payments.put(p.id(),updated);
        eventIds.put(eventId,fingerprint);
        events.add(new Event(eventId,type,p.id(),now(),"Verified mock provider event"));
        return updated;
    }

    public synchronized Payment refund(String paymentId, long amount, String key) {
        Payment p = get(paymentId);
        key = "refund:" + checked(key,"Idempotency key",128);
        String fingerprint = paymentId + "|" + amount;
        Payment duplicate = prior(key,fingerprint);
        if (duplicate != null) return duplicate;
        if (p.status() != Status.SUCCEEDED && p.status() != Status.PARTIALLY_REFUNDED)
            throw new Conflict("Only successful payments can be refunded");
        if (amount <= 0 || amount > p.amount() - p.refunded())
            throw new IllegalArgumentException("Refund exceeds refundable balance or is non-positive");
        long total = p.refunded() + amount;
        Status next = total == p.amount() ? Status.REFUNDED : Status.PARTIALLY_REFUNDED;
        Payment result = new Payment(p.id(),p.reference(),p.amount(),p.currency(),p.provider(),next,total,p.createdAt());
        payments.put(p.id(),result);
        keys.put(key,new Saved(fingerprint,p.id()));
        log("refund.succeeded",p.id(),"Mock refund of " + amount + " minor units");
        return result;
    }

    public synchronized Payment get(String paymentId) {
        Payment p = payments.get(paymentId);
        if (p == null) throw new NoSuchElementException("Payment not found");
        return p;
    }
    public synchronized Snapshot snapshot() {
        return new Snapshot(payments.values().stream().toList().reversed(),List.copyOf(events).reversed());
    }
    public synchronized void reset() { payments.clear(); keys.clear(); eventIds.clear(); events.clear(); }
    private Payment prior(String key,String fingerprint) {
        Saved saved = keys.get(key);
        if (saved == null) return null;
        if (!saved.fingerprint().equals(fingerprint)) throw new Conflict("Idempotency key reused with different parameters");
        return get(saved.paymentId());
    }
    private static String checked(String s,String label,int max) {
        if (s == null || s.isBlank() || s.length() > max || s.indexOf('|') >= 0)
            throw new IllegalArgumentException(label + " is required and must be at most " + max + " characters");
        return s.trim();
    }
    private void log(String type,String paymentId,String detail) { events.add(new Event(id("evt"),type,paymentId,now(),detail)); }
    public static String id(String prefix) { return prefix + "_" + UUID.randomUUID().toString().replace("-",""); }
    private static String now() { return Instant.now().toString(); }
    public static final class Conflict extends RuntimeException { public Conflict(String message) { super(message); } }
}
