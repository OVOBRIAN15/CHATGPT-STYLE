# OVOBRIAN AI — Phase 3 Authentication Setup (Supabase)

OVOBRIAN AI uses **Supabase Authentication** with a PostgreSQL `public.profiles` table protected by forced **Row Level Security (RLS)** and a server-side Edge Function (`delete-account`) for permanent account deletion.

> **Security boundary:** Only the client-safe `SUPABASE_URL` and `SUPABASE_ANON_KEY` (publishable key) are used in the Android app. **Never** add `SUPABASE_SERVICE_ROLE_KEY` to `.env`, `.env.example`, or AI Studio Secrets for the Android client.

---

## 1. Configure Client Secrets in AI Studio

Open the **Secrets** panel in AI Studio and add:

| Secret Name | Value | Notes |
| --- | --- | --- |
| `SUPABASE_URL` | `https://<your-project-ref>.supabase.co` | Must use `https://` |
| `SUPABASE_ANON_KEY` | `<your-supabase-anon-or-publishable-key>` | Client-safe public key |

Until both values are provided (replacing `MY_SUPABASE_URL` / `MY_SUPABASE_ANON_KEY`), the app honestly reports Supabase as unconfigured and does **not** simulate login. Public chat remains usable without signing in.

---

## 2. Database Migration & Forced RLS

Run `/supabase/migrations/001_profiles_rls.sql` in your Supabase SQL Editor (or via `supabase db push`):

- Creates `public.profiles` linked to `auth.users(id) ON DELETE CASCADE`.
- Enforces HTTPS-only avatar URLs, allowed theme values (`system`, `light`, `dark`), and allowed account statuses.
- Auto-provisions a profile row on signup via `handle_new_auth_user`.
- Protects `id`, `created_at`, and `account_status` from client edits via `handle_profile_before_update`.
- Enables and forces **Row Level Security (RLS)** with `SELECT` and `UPDATE` policies scoped strictly to `auth.uid() = id`. Direct client `INSERT` and `DELETE` are revoked.

---

## 3. Redirect URLs & Google OAuth

In your Supabase Dashboard under **Authentication → URL Configuration**:

1. Add the Android deep-link callback to **Redirect URLs**:
   ```text
   ovobrianai://auth/callback
   ```
2. Under **Authentication → Providers → Google**:
   - Enable the Google provider.
   - Enter your Google Cloud OAuth **Client ID** and **Client Secret**.
   - Add Supabase's callback URL (`https://<your-project-ref>.supabase.co/auth/v1/callback`) to your Google Cloud OAuth **Authorized redirect URIs**.

The Android app handles `ovobrianai://auth/callback` in `MainActivity` (`onCreate` and `onNewIntent`) with strict allowlist validation in `AuthValidation.isAllowedRedirectUri`.

---

## 4. Email Authentication Templates

Under **Authentication → Email Templates** (confirm signup, reset password):

- Ensure redirect links use `ovobrianai://auth/callback` (Supabase automatically passes the `redirect_to` query parameter sent by the app when it matches the allowlist).
- Confirm **Confirm email** is enabled if you want email verification enforced before sign-in.

---

## 5. Deploy Permanent Account Deletion Edge Function

Account deletion requires privileged `auth.admin.deleteUser(...)`, so it runs strictly server-side in `/supabase/functions/delete-account/index.ts`.

```bash
supabase functions deploy delete-account
```

Ensure `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY` are configured in your Supabase Edge Function runtime secrets (never in the Android APK).

---

## 6. Verification Checklist

- Email sign-up validates name, email, password strength (8+, upper/lower/number), and password confirmation.
- Email login supports show/hide password, remember-session toggle, and redirects unverified users to the verification screen.
- Forgot password returns a neutral confirmation message to prevent account enumeration.
- Password reset deep link (`type=recovery`) opens the Reset Password screen.
- Profile screen requires authentication (unauthenticated access redirects to Login and returns to Profile after sign-in).
- Sessions are encrypted at rest with Android Keystore (`AES/GCM/NoPadding`).
- Permanent account deletion requires typing `DELETE` and calls the authenticated Edge Function.
