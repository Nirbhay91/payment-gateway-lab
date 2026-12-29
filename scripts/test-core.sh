#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac --release 21 -d "$out" src/main/java/com/nirbhay/payment/PaymentEngine.java src/main/java/com/nirbhay/payment/WebhookSigner.java src/test/java/com/nirbhay/payment/CoreSmoke.java
java -cp "$out" com.nirbhay.payment.CoreSmoke
