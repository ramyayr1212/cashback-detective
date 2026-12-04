# Cashback Detective v1.0.0

This first competition release demonstrates cashback and refund reconciliation using fictional data and rules. It is intended for loopback use. Real statements and unverified issuer rules are outside its supported scope.

## Start the demo

Extract the release source archive or clone the repository at the published `v1.0.0` tag after the release is available. Use Git for cloning, OpenSSL to generate database secrets, and Docker Engine with Compose v2 or Docker Desktop to run the stack. Run from the source directory:

```sh
scripts/setup-competition
docker compose --env-file .env.competition -f compose.demo.yaml up -d --build --wait --wait-timeout 120
```

Open [the local demo](http://127.0.0.1:8088/). Choose **Open synthetic demo**, then **Start synthetic demo**. PostgreSQL stays on the private Compose network. The app rejects arbitrary uploads in this profile.

## Five-minute judge walkthrough

1. On **Overview**, select **Feb 2026** and the potential discrepancy status. The fictional cycle shows **₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential cashback discrepancy**.
2. Open the cashback evidence. Review the calculation, see why the result applies to the billing cycle, and generate a complaint draft for review. The app never sends it.
3. Open **Cashback** to run reconciliation and download the CSV and PDF. Open **Refunds** to view the example with ₹500.00 expected and ₹200.00 credited.
4. Under **Synthetic demo**, preview and confirm the bundled statement. Preview it again to see duplicate prevention.
5. On **Overview**, explore the automation section and enable a monthly schedule if desired. Scheduled work runs when the app is running and the slot is due. Use **Review demo reset** to finish.

Run `docker compose --env-file .env.competition -f compose.demo.yaml down` to stop the stack while preserving its synthetic database. See the [deployment guide](07-deployment.md) for health checks, port conflicts, secret mounts, recovery, and platform coverage.

## Downloads and integrity

The versioned source archive contains the Compose configuration, Dockerfiles, secret initialization, synthetic fixtures, documentation and MIT license. The separate executable Spring Boot JAR contains the packaged React frontend and targets Java 21. The verified startup path is the source archive and Compose, which supplies PostgreSQL, the synthetic profile and credentials. Verify downloads with `sha256sum -c SHA256SUMS` or `shasum -a 256 -c SHA256SUMS` on macOS. The Git tag and download filenames use the competition release version. The application build retains its existing Maven snapshot version internally.

## Known limits

The fixture is an aggregate credit comparison and does not establish the cause of a discrepancy or an actual loss. Real Flipkart Axis Bank formats and terms remain unverified. Hosted security controls, open Spring advisories and a completed container vulnerability scan remain outside this release verification. See the [release verification](07-deployment.md#milestone-73--runnable-competition-release) for end-to-end evidence and platform limits.
