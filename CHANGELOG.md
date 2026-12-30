# Changelog

Versions follow [Semantic Versioning](https://semver.org/).

## [1.0.7] - 2026-12-30

Still opens the test gateway (`portaltest.qredit.tech`). No code changes needed
to update from 1.0.6.

- Google Pay works inside the payment screen: its button on the card form opens
  the phone's own Google Pay sheet. It needs Google Play services 25.18.30 and
  Android System WebView 137, or later. On other phones the customer pays by
  typing the card, as before.
- Adds one dependency, `androidx.webkit:webkit:1.14.0`, and three `queries`
  entries that merge into the app's manifest by themselves.

## [1.0.6] - 2026-12-17

Still opens the test gateway (`portaltest.qredit.tech`). No code changes needed
to update from 1.0.5.

- The message of a `CANCEL` from back or the close button now says what
  happened: *"The customer closed the payment screen before completing the
  payment. The payment request was not cancelled."* It used to say "Payment
  cancelled by user", but leaving the screen cancels nothing: the payment
  request stays as it was. The status is still `CANCEL`.
- A screen that ends with no result at all says *"The payment screen closed
  before the payment was completed. The payment request was not cancelled."*

## [1.0.5] - 2026-12-17

Still opens the test gateway (`portaltest.qredit.tech`). No code changes needed
to update from 1.0.4. **Every app should update.**

- **Security:** a payment result is now taken only from the gateway's own page.
  Before, any frame inside the payment page, such as the card form's, or an
  outside page the payer was sent to, could end the session with a result of
  its own, `SUCCESS` included.
- Removed the `payment-success`, `payment-cancel` and `payment-error` links of
  older gateways. No gateway uses them, and any frame could open them.

As before, confirm a payment on your server before you deliver the order. The
result in the app is for the screen, not proof of payment.

## [1.0.4] - 2026-12-16

Still opens the test gateway (`portaltest.qredit.tech`). No code changes needed
to update from 1.0.3.

- The back key and the close button no longer report `CANCEL` once the payment
  has gone through: the app gets `SUCCESS`, the same as pressing Finish. Back
  on the open invoice returns to the confirmation instead of closing the
  screen. Needs a gateway that answers `window.qreditCheckoutBack`; with an
  older one both still return `CANCEL`.
- The header is dark text on white. It was white on light grey and could not be
  read.

## [1.0.3] - 2026-12-16

Still opens the test gateway (`portaltest.qredit.tech`).

- **Breaking:** `PaymentConfig` has a new required field, `clientVersion`: the
  version of your app, e.g. `"1.0.0"`. Code that does not pass it no longer
  compiles. The gateway sends it as the `Client-Version` header on every
  backend call. It is not part of the request signature.
  A gateway that does not know the parameter ignores it.
- The docs now say what `url` is: the signing endpoint on your server. The
  examples showed a callback address.
- The WebView is destroyed when the payment screen closes. Before, its
  renderer and JavaScript outlived the screen, so the gateway's five-second
  status poll kept running after the customer had left, and the JS bridge kept
  the closed Activity in memory.
- The WebView pauses with the screen, so the poll stops while the app is in
  the background.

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
