package com.nirbhay.payment;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class CoreSmoke {
    public static void main(String[] args) {
        PaymentEngine e = new PaymentEngine();
        var p = e.create("Order 101", 150000,"INR","RAZORPAY","c1");
        require(p.status()==PaymentEngine.Status.PENDING,"new payment pending");
        require(e.create("Order 101",150000,"INR","RAZORPAY","c1").id().equals(p.id()),"create idempotency");
        rejects(() -> e.create("Order 101",160000,"INR","RAZORPAY","c1"),"key conflict");
        String initialId = p.id();
        rejects(() -> e.refund(initialId,100,"r0"),"no refund on pending");
        p = e.applyEvent("ev1",p.id(),"payment.succeeded");
        final String id = p.id();
        require(p.status()==PaymentEngine.Status.SUCCEEDED,"successful payment");
        require(e.applyEvent("ev1",id,"payment.succeeded").status()==PaymentEngine.Status.SUCCEEDED,"event replay");
        rejects(() -> e.applyEvent("ev1",id,"payment.failed"),"event collision");
        rejects(() -> e.applyEvent("ev2",id,"payment.failed"),"terminal transition");
        require(e.refund(id,50000,"r1").status()==PaymentEngine.Status.PARTIALLY_REFUNDED,"partial refund");
        require(e.refund(id,50000,"r1").refunded()==50000,"refund replay");
        rejects(() -> e.refund(id,100001,"r2"),"over-refund");
        require(e.refund(id,100000,"r3").status()==PaymentEngine.Status.REFUNDED,"full refund");
        require(e.snapshot().events().size()==4,"replay not logged twice");
        byte[] key = new byte[32]; Arrays.fill(key,(byte) 1);
        var signer = new WebhookSigner(key,Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"),ZoneOffset.UTC));
        byte[] body="hello".getBytes(StandardCharsets.UTF_8);
        String sig=signer.sign(signer.now(),body);
        require(signer.verify(signer.now(),body,sig),"valid signed webhook");
        require(!signer.verify(signer.now(),"changed".getBytes(StandardCharsets.UTF_8),sig),"tampered webhook");
        require(!signer.verify(signer.now()-301,body,signer.sign(signer.now()-301,body)),"stale webhook");
        System.out.println("PASS: 16 Java core checks");
    }
    private static void require(boolean ok,String label) { if(!ok) throw new AssertionError(label); }
    private static void rejects(Runnable op,String label) { try { op.run(); } catch(RuntimeException expected) { return; } throw new AssertionError(label); }
}
