# Optional Prangon TURN relay

This is staged source, not a configured relay. No Cloudflare account, TURN key, paid usage or deployment was created.

## Why and how
Prangon has peer-to-peer WebRTC signaling with participant-scoped durable invitations. STUN cannot reliably traverse every carrier NAT/firewall. The optional relay is Cloudflare Realtime TURN; its documented credential endpoint returns ephemeral ICE servers, not a long-term key. See [Cloudflare credential generation](https://developers.cloudflare.com/realtime/turn/generate-credentials/).

- Edge endpoint: `POST /functions/v1/turn-credentials`, authenticated Supabase bearer, JSON `{callId, peerId}`.
- Edge verifies the actual user with Supabase Auth `getUser` and denies anonymous users. The service-only SQL reservation confirms existing active call membership or a legitimate outbound follow before the SDP offer exists, checks blocking/account restrictions and atomically limits each actor to 3 requests per call, 8 per two minutes, 60 per 24h.
- Fixed 21,720-second TTL covers a maximum 6-hour accepted call plus ringing and clock/request margin. Credential issuance is limited, but a TURN credential is reusable until expiry; it is not cryptographically bound to one peer and these limits are not a byte/billing cap.
- Provider key and secret remain in server secrets. Clients keep ephemeral credentials only in the active call's peer configuration, never durable storage, source, or diagnostics. Both clients use ordinary ICE policy to prefer direct connectivity and allow relay. Availability of credentials is not proof relay traffic was selected.
- Empty/unconfigured secret, provider outage, malformed response or rate limit falls back to original STUN only with explicit UI diagnostic. No guarantee of connection without a relay.

## Owner-approved setup (later)
1. Review [official TURN FAQ](https://developers.cloudflare.com/realtime/turn/faq/) and [Realtime pricing](https://developers.cloudflare.com/realtime/sfu/platform/pricing/). Current documented 1,000 GB/month combined allowance with $0.05 per GB overage is not a hard cap. Confirm willingness to enable billable usage and monitor provider usage before creating or configuring a key.
2. In Cloudflare dashboard, Realtime → TURN Server, create a dedicated Prangon TURN key after approval. Store its **key ID** and **key secret** directly in Supabase Edge Function Secrets as `CLOUDFLARE_TURN_KEY_ID` and `CLOUDFLARE_TURN_KEY_SECRET`. Never commit or send the secret in chat, APK, web config, Vite env or SQL. If possible use a restricted staging key first; rotate/revoke from dashboard if compromised.
3. Review and apply `supabase/migrations/20261231113000_turn_credential_reservations.sql`. It only creates a private issuance ledger and service-only RPC. It does not alter or deploy pending group/private media migrations. Deploy `turn-credentials` Edge function with its explicit Auth getUser verification (the staged `config.toml` disables gateway legacy JWT verification for only this endpoint).
4. Publish compatible web source and rebuild private native APK including the existing verified WebRTC AAR. No extra native dependency is needed for TURN. With secrets absent the endpoint returns `relayAvailable:false, reason:not_configured`; old clients still use existing signaling.
5. Test using authorized test accounts on different real Wi-Fi/mobile networks. First check relay-only ICE gathering in a temporary test harness, as Cloudflare's docs describe; report only relay candidate type (no candidate IP, username or password). Then complete audio/video calls on actual Android and web peers, including answer, audio/video, reconnect and hangup. For real calls use normal mixed ICE policy; inspect selected pair types in getStats without recording IPs/credentials.

## Limitations
- Credential minting and configuration tests are mocked; no real provider key or live relay allocation was accessed.
- Native calls remain foreground-only until an authorized foreground service/background call flow is implemented and device-tested; TURN does not change this.
- Actual NAT/carrier, codec, microphone, camera, device-specific audio routing, remote media quality, and selected pair reliability require physical tests.
