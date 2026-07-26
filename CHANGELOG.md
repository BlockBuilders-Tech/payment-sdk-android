# Changelog

Versions follow [Semantic Versioning](https://semver.org/).

## [1.0.0] - 2026-07-23

First public release: native Android SDK for the BlockBuilders payment gateway.

- `PaymentConfig`, `PaymentResult`, `PaymentStatus`.
- Two entry points: `PaymentSDK.start(...)` with web-style `PaymentCallbacks`
  (onLoad / onSuccess / onCancel / onFail / onError / onPending / onFinish),
  and `PaymentContract` for the Activity Result API.
- Typed result fields: `reference`, `orderReference`, `transactionId`, `amount`,
  `currency`, `timestamp`; anything else in `extras`; original payload in `rawJson`.
- WebView bridge listens on BOTH transports (`payment-result` CustomEvent and
  `postMessage`), matching paymentwidget.js v1.0.8, with de-duping.
- Cache-busting `_t` param on the gateway URL.
- `PENDING` keeps the screen open; close button and system back return `CANCEL`.
