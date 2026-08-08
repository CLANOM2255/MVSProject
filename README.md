# MVS Messenger

An Android messenger with end-to-end encryption. Java client, custom Spring Boot server.

The defining property: **the server cannot read the conversation.** It stores and routes ciphertext without ever holding a key that would decrypt it.

---

## Stack

**Client** — Java 17, Android SDK 26+, XML layouts, Material 3, MVVM (ViewModel + LiveData), Retrofit, OkHttp, ViewBinding

**Server** — Java 17, Spring Boot 3.3, Spring Security, Spring Data JPA, WebSocket, H2 / PostgreSQL

**Cryptography** — EC P-256, ECDH, HKDF-SHA256, AES-256-GCM, BCrypt, JWT

---

## Features

- Registration and login with BCrypt-hashed passwords and JWT sessions
- Real-time messaging over WebSocket, authenticated during the handshake
- End-to-end encrypted text messages
- End-to-end encrypted images, protected by the same session key as text
- Unread badges in the contact list, updated live
- Notifications for messages arriving outside the open conversation
- Offline delivery: messages queue server-side and flush on reconnect
- Automatic reconnection with exponential backoff
- Key publication that self-heals for devices that were already signed in

---

## How it works

```
┌─────────────────┐                                    ┌─────────────────┐
│    Device A     │                                    │    Device B     │
│                 │                                    │                 │
│   private key   │                                    │   private key   │
│  (never leaves  │                                    │  (never leaves  │
│   this device)  │                                    │   this device)  │
│        │        │                                    │        │        │
│        ▼        │                                    │        ▼        │
│   ECDH + HKDF ◄─┼───── B's public key ──────┐   ┌────┼─► ECDH + HKDF   │
│        │        │                           │   │    │        │        │
│        ▼        │   ┌───────────────────────┴───┴┐   │        ▼        │
│  AES-256 key    │   │           SERVER           │   │  AES-256 key    │
│   (identical)   │   │                            │   │   (identical)   │
│        │        │   │  stores: public keys       │   │        │        │
│        ▼        │   │          ciphertext        │   │        ▲        │
│    encrypt ─────┼──►│                            │──►┼───── decrypt    │
│  AES-256-GCM    │   │  never sees: private keys  │   │                 │
│                 │   │               plaintext    │   │                 │
└─────────────────┘   └────────────────────────────┘   └─────────────────┘
```

**1. Registration.** The device generates an EC key pair on curve P-256. The public half is published to the server; the private half is written to `EncryptedSharedPreferences`, a file encrypted with AES-256-GCM under a master key held in the hardware-backed Android Keystore.

**2. Key agreement.** When a chat opens, the client fetches the peer's public key and performs ECDH with its own private key. The peer mirrors the operation. Elliptic curve arithmetic guarantees both arrive at the same shared secret without it ever crossing the network.

**3. Key derivation.** The raw ECDH output is a coordinate on the curve, not a uniformly distributed string, so it is unsuitable as an AES key directly. HKDF-SHA256 flattens that distribution and binds the result to this specific pair of participants through its `info` parameter.

**4. Exchange.** Every message is encrypted with AES-256-GCM under a fresh random 12-byte IV. GCM provides authenticity alongside confidentiality: flipping a single bit of ciphertext makes decryption fail rather than silently return garbage.

**Images** follow the identical path. A picked photo is downscaled, JPEG-compressed, Base64 encoded and handed to the same `encrypt` call, then pushed through the same socket. Reusing the text pipeline means photos inherit the same protection with no new endpoint and no window in which an unencrypted file exists on the server.

---

## Verifying the encryption is real

Start the server, exchange a few messages, then open `http://localhost:8080/h2-console` and run:

```sql
SELECT SENDER_ID, RECIPIENT_ID, TYPE, CIPHERTEXT, IV FROM MESSAGES;
```

Every `CIPHERTEXT` is an opaque Base64 blob, and nothing on the server can turn it back into text — the private keys are not there.

Send the same word twice and compare the rows: the ciphertexts differ completely. That is the random IV doing its job.

A second, structural check: `ChatWebSocketHandler` on the server contains no reference to message content whatsoever. It receives a string, persists it and forwards it. Encryption was added after that class was written, and it required no changes to it.

---

## Design decisions

**BCrypt with cost 12 rather than SHA-256.** BCrypt is deliberately slow and self-salting. A bare hash function is computable at billions of guesses per second on a GPU. In the database, two users sharing a password have entirely different hashes — that is the salt.

**JWT rather than server-side sessions.** No authentication state is kept on the server, so any instance can verify a token with its own secret and the service scales horizontally. The cost is that a token cannot be revoked early, which is why its lifetime is capped at a week.

**Identical error message for "unknown username" and "wrong password".** Distinct wording would let an attacker enumerate which accounts exist.

**WebSocket authentication in the handshake, not in the first frame.** Rejecting in `beforeHandshake` returns an HTTP error and the socket is never opened, so an unauthenticated client consumes no resources at all.

**JWT in the `Authorization` header, not a query parameter.** URLs containing tokens end up in proxy logs, server logs and browser history. Headers do not.

**A hand-written WebSocket layer instead of STOMP.** The only widely used Android STOMP library has been unmaintained for years and pulls in RxJava. This reuses the OkHttp instance already needed for REST, adds no dependency and keeps the protocol explicit.

**A hand-written HKDF instead of BouncyCastle.** The JDK ships no HKDF, and adding a crypto library for thirty lines of RFC 5869 is a poor trade. The implementation is covered by tests and was checked against the RFC test vectors.

**A fresh IV per message.** Reusing an IV under GCM is catastrophic: two messages sharing one reveal the XOR of their plaintexts and allow the authentication tag to be forged. `sameText_producesDifferentCiphertextEveryTime` asserts this across a hundred iterations.

**Images inline rather than through a separate upload.** Fewer moving parts and, more importantly, no code path where an unencrypted blob touches the server. The trade-off is a size ceiling, handled by downscaling to 1280px and stepping quality down until the payload fits the frame limit.

**Key pairs are namespaced per account and survive logout.** An earlier version erased them on sign-out, which was too blunt: logging back in regenerated the pair and every previous message — including the user's own — became permanently unreadable. A key pair identifies "this account on this device", so it has to outlive a session. Reading it still requires the account password, and the store is encrypted under a hardware-backed key. `forgetAccount()` exists for a deliberate reset.

**The sign-up key pair is held in memory until the server accepts the registration.** A failed sign-up therefore leaves no orphaned key on the device.

**One WebSocket for the whole app, not one per screen.** Unread badges and notifications must work anywhere in the app, so the connection cannot belong to a single chat screen. Opening a second socket was not an option either: the server keys sessions by user. `MessageBus` owns the one connection and screens subscribe to it.

**The session registry holds a set of sessions per user, not one.** A single account legitimately has several live connections — a second device, or the overlap during a reconnect before the old socket times out. Storing one would silently evict the earlier connection and messages would disappear into a socket nobody reads.

**Notifications name the sender but never show the message.** The app could decrypt it, but a notification is drawn by the system UI and visible on a locked screen, so putting plaintext there would give back part of what the encryption protects.

**Read state has exactly one owner.** The contact list and the chat screen both react to the same inbound message, and both could decide independently whether it counts as unread. Two sources of truth for one fact is how a badge ends up contradicting the screen the user is looking at, so `MessageBus` decides and the screens follow. It also updates them locally rather than waiting for the server round trip, since a refetch racing the write would restore a count that is already stale.

**"Delivered" and "read" are separate flags.** A message can reach the device and still be unread. Delivery retries key off one, unread counters and notifications off the other; collapsing them would break one of the two.

**Unread totals are aggregated in SQL.** `GROUP BY` returns a handful of pairs in one indexed pass, instead of shipping every unread message body to the client to be counted.

**Tomcat's text frame buffer raised to 4 MB.** The 8 KB default silently drops any image payload — the kind of limit that produces a bug report saying only "images do not work".

---

## Known limitations

Each of these is a consequence of a deliberate choice, not an oversight.

**No forward secrecy.** The key pair is static for the lifetime of the account, so a compromised private key exposes the entire history. Signal addresses this with the Double Ratchet, deriving a fresh key per message. That is substantially more work than this project's scope allowed.

**No key authenticity verification.** Public keys are taken from the server as-is, so a malicious server could substitute its own and mount a man-in-the-middle attack. Production messengers guard against this with fingerprint comparison — WhatsApp's security code, Signal's QR scan.

**The WebSocket session registry lives in one process.** With multiple server instances, two participants could land on different nodes and never see each other. A shared broker (Redis Pub/Sub, RabbitMQ) is the standard fix.

**Changing devices loses history.** The private key never leaves the device, so a new phone generates a new pair and older messages become permanently unreadable. This is the honest cost of never duplicating a private key — if the server could help recover it, the server could also read the conversation.

**The key pair is generated outside the Android Keystore.** Keystore support for ECDH key agreement (`PURPOSE_AGREE_KEY`) requires API 31, while this project targets API 26 and up. The private key is stored encrypted under a Keystore master key, but is briefly present in process memory while the shared secret is computed.

**Secrets come from the environment.** The JWT signing key and the database credentials are read from environment variables with development fallbacks, so the project runs immediately after a clone without shipping a production secret in the repository. Override with `APP_JWT_SECRET`.

**Cleartext HTTP.** Permitted only for loopback during local development, scoped in `network_security_config.xml`. A production build requires HTTPS. Note that even an intercepted connection reveals nothing readable, because message contents are already encrypted at the application layer.

**Notifications need the app process alive.** The WebSocket lives inside the app, so a swiped-away or system-killed process receives nothing until it is reopened. Waking a dead app requires a push service such as FCM, which means a Firebase project and a server-side push integration. Queued messages are still delivered in full on the next launch.

**Image size ceiling.** Roughly 900 KB of Base64 after compression. Larger photos are rejected rather than silently degraded further.

---

## Running the project

**Server**

```
cd server
gradlew.bat bootRun
```

Listens on port 8080 with a file-backed H2 database created automatically — no infrastructure setup required.

For PostgreSQL: `docker compose up -d`, then `gradlew.bat bootRun --args='--spring.profiles.active=postgres'`. No code changes are involved.

**Client**

Open the project in Android Studio, sync Gradle, then forward the port to the device:

```
adb reverse tcp:8080 tcp:8080
```

Run on an emulator. Exercising a conversation needs two devices, and the forward is per-device:

```
adb -s emulator-5554 reverse tcp:8080 tcp:8080
adb -s emulator-5556 reverse tcp:8080 tcp:8080
```

The forward is lost when a device restarts and must be re-established.

---

## Tests

```
gradlew.bat test
```

`CryptoBoxTest` covers the cryptographic core in thirteen cases: round trip, absence of plaintext in the ciphertext, IV uniqueness across a hundred iterations, both ECDH parties deriving an identical key, rejection of a foreign key, rejection of a single flipped bit in the ciphertext, rejection of a tampered IV, key independence across conversations, Base64 key round trip, Unicode and long text, and an image-sized payload.

The core (`CryptoBox`) has no Android dependency by design, so the suite runs on a plain JVM in well under a second. Everything platform-specific lives in `CryptoManager`.

The HKDF implementation was verified against the RFC 5869 test vectors.

---

## Project structure

```
app/src/main/java/com/mvs/messenger/
├── crypto/          CryptoBox (core), CryptoManager (storage), Hkdf, ImageCodec
├── data/
│   ├── local/       SessionManager — JWT in EncryptedSharedPreferences
│   ├── remote/      Retrofit, WebSocket client, JWT interceptor
│   ├── model/       DTOs
│   └── repository/  Auth, User, Message
├── ui/
│   ├── auth/        Welcome, Login, Register
│   ├── chats/       contact list
│   └── chat/        conversation screen
└── util/            ApiResult

server/src/main/java/com/mvs/messenger/
├── config/          Security, WebSocket, error handling
├── security/        JWT issue, verify, filter
├── websocket/       handshake auth, session registry, routing
├── model/           User, Message, MessageType
├── repository/      Spring Data JPA
├── service/         Auth, Message
├── controller/      REST
└── dto/
```
