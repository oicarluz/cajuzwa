# Feed 0.1.138
- Feed gear exposes independent persisted switches for automatic image/video download, autoplay and mobile/metered data (all initially enabled, only focused media).
- LazyList visible offsets, not global coordinates or scroll idle, select the centered video during scrolling. Single player. Download focus independent of autoplay; cached files play with download disabled.
- Feed requests are automatic and scoped to visual Status/newsletter, never view-once, expired or revoked, locked or hidden; service uses explicit Feed settings, not ordinary conversation policy or user-initiated override. No read/view receipt.
- Automated policy, scroll geometry, settings UI and regression tests; device network/decode verification still required.
