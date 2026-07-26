# Publishing & Versioning

## Part 1 — Where to publish

Four realistic options, easiest first. Pick based on **who consumes the SDK**.

### 1. Just hand over the AAR file
Build it, send `paymentsdk-release.aar`, merchant drops it in `app/libs/`.

- **Good for:** 1–2 merchants, internal use, early testing.
- **Bad:** no auto-updates, merchant must re-list your dependencies by hand,
  you lose track of who runs which version.

---

### 2. JitPack — easiest real repository
JitPack builds straight from your Git tags. No accounts to set up, no signing,
no upload step. You push a tag; JitPack compiles it on demand.

1. Push this project to GitHub (public repo).
2. Create a release/tag `1.0.0`.
3. Go to jitpack.io, look up `YOUR_USER/payment-sdk-android`, hit **Get it**.

Merchants then add:
```kotlin
// settings.gradle.kts
repositories {
    google()
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
}

// app/build.gradle.kts
implementation("com.github.YOUR_USER:payment-sdk-android:1.0.0")
```

- **Good for:** fast public distribution, zero infrastructure. Transitive deps
  resolve automatically. Private repos supported on a paid plan.
- **Bad:** coordinates are `com.github.you:repo`, not your own brand namespace.
  Builds happen on JitPack's servers, so their build must succeed (that's why
  `jitpack.yml` pins JDK 17 — AGP 8 requires it).

---

### 3. GitHub Packages — best for private / controlled distribution
The included workflow (`.github/workflows/publish.yml`) already does this on
every version tag.

Merchants add a repository block **with credentials** — this is the catch:
```kotlin
maven {
    url = uri("https://maven.pkg.github.com/YOUR_USER/payment-sdk-android")
    credentials {
        username = "their-github-username"
        password = "their-personal-access-token"  // needs read:packages
    }
}
```

- **Good for:** private SDKs, controlling exactly who can pull it, no cost.
- **Bad:** **every consumer needs a GitHub token.** For a payment SDK given to
  external merchants, that's real friction. Fine for internal teams.

---

### 4. Maven Central — the professional choice for a public payment SDK
Merchants add nothing but the dependency line. No tokens, no extra repository.

You can claim the namespace **`ps.blockbuilders`** because you own
`blockbuilders.ps` — <cite index="8-1">namespace ownership is proven by adding a DNS TXT record</cite>
with the verification key the portal gives you.

Steps:
1. Create an account at `central.sonatype.com`. <cite index="10-1">Signing up with GitHub automatically grants you a verified `io.github.<username>` namespace</cite>
   if you'd rather skip DNS.
2. Register namespace `ps.blockbuilders` → add the DNS TXT record → verify
   (usually minutes).
3. Generate a **user token** in the portal. <cite index="9-1">Maven Central no longer uses a plain username and password; it authenticates with a user token.</cite>
4. Create a GPG key and publish the public half to a keyserver — all artifacts
   must be signed.
5. Put the credentials in `~/.gradle/gradle.properties` (NOT in the repo):
   ```properties
   mavenCentralUsername=<token username>
   mavenCentralPassword=<token value>
   signingInMemoryKey=<armored private key>
   signingInMemoryKeyPassword=<key passphrase>
   ```
6. Publish, then hit **Publish** in the portal. <cite index="7-1">Artifacts typically become publicly available 15–30 minutes after release, though it can take several hours, and longer to become searchable.</cite>

Merchants then just write:
```kotlin
implementation("ps.blockbuilders:paymentsdk:1.0.0")
```

- **Good for:** a public SDK with your own brand namespace and zero merchant setup.
- **Bad:** most setup work (DNS + GPG), and it's permanent —
  <cite index="12-1">once released, you cannot remove, update, or modify a published component.</cite>

> The build file uses the standard `maven-publish` + `signing` plugins. Many
> teams instead use the `com.vanniktech.maven.publish` plugin, which wraps the
> Central Portal upload and signing into one task — worth considering if step 6
> feels fiddly.

---

### Recommendation

For a payment gateway SDK handed to external merchants: **Maven Central**, with
**JitPack** as the quick interim option while you're still iterating. Use
**GitHub Packages** only if the SDK stays private to your own team.

---

## Part 2 — Versioning

### One place to change
`gradle.properties` holds the version:
```properties
SDK_VERSION=1.0.0
```
`build.gradle.kts` reads it for the Maven coordinates *and* injects it into
`BuildConfig.SDK_VERSION`, so the version can never drift between the two.

### Semantic versioning for an SDK

`MAJOR.MINOR.PATCH` — the question that decides which digit moves is
**"what does this do to a merchant who upgrades without reading anything?"**

| Change | Bump | Example in this SDK |
| --- | --- | --- |
| Bug fix, nothing breaks | **PATCH** `1.0.0 → 1.0.1` | Fix `fromJson` mis-parsing a status; retry button not clearing the error |
| New feature, old code still compiles | **MINOR** `1.0.1 → 1.1.0` | Add a `theme` field to `PaymentConfig` (with a default); add a new `PaymentStatus` handler |
| Existing merchant code breaks | **MAJOR** `1.1.0 → 2.0.0` | Rename `PaymentContract`; remove a field from `PaymentConfig`; raise `minSdk`; change what `PENDING` does |

Two SDK-specific traps worth knowing:

- **Adding an enum value is not always safe.** If you add a fifth
  `PaymentStatus`, every merchant's exhaustive `when` block stops compiling.
  That's a MAJOR by the rule above.
- **Adding a required constructor parameter is MAJOR.** Adding one *with a
  default value* is MINOR. Prefer defaults.

### Pre-release and snapshot versions
- `1.1.0-SNAPSHOT` — work in progress. Snapshots can be overwritten, so testers
  always get the newest build. <cite index="7-1">Note that Maven Central will not accept a version ending in `-SNAPSHOT`.</cite>
- `1.1.0-beta1` — a real, immutable release you want merchants to opt into.

### The release flow

```bash
./release.sh 1.0.1          # bumps gradle.properties, commits, tags v1.0.1
git push && git push origin v1.0.1
```

The script refuses invalid semver and refuses to reuse an existing tag. Pushing
the tag triggers `.github/workflows/publish.yml`, which **verifies the tag
matches `SDK_VERSION`** before building — that guard is what stops the classic
mistake of tagging `v1.0.1` while the properties file still says `1.0.0`.

For JitPack, the tag alone is enough; JitPack builds it on first request.

### The one rule that matters
**Never reuse a version number.** Not on Maven Central (impossible), and not
anywhere else either — merchants and CI caches will hold a stale artifact under
a name you've since changed, and you'll spend a day debugging a bug that no
longer exists in your source. Broke something in 1.0.1? Ship 1.0.2.

### Keep a CHANGELOG
Merchants integrating a payment SDK need to know whether an upgrade is safe.
A `CHANGELOG.md` with a section per version, and a one-line
"Breaking changes" note on every MAJOR, saves you support emails.
