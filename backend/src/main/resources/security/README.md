# Offline common-password denylist

Vendored from [SecLists](https://github.com/danielmiessler/SecLists/blob/16f750cd4548d4508bab061f474cda9a63da00f6/Passwords/Common-Credentials/10k-most-common.txt), commit `16f750cd4548d4508bab061f474cda9a63da00f6`, reviewed 30 November 2026. Upstream blob SHA: `a93ea7f91f095b38728795ecd6ec731e59b8c112`. The adjacent license is the upstream MIT license.

Password creation/change compares against this list locally (case-insensitive denylist lookup only; the accepted password itself is never normalized). This is a finite common-password screen, not proof that a password has never appeared in a breach. Review upstream updates with each authentication release and at least monthly; replace through a reviewed commit, record its source/hash and rerun policy tests. No user's password is sent to an external service.
