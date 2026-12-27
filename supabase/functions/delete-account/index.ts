// OVOBRIAN AI — Phase 3: Secure Server-Side Account Deletion Edge Function
// Deploy with: supabase functions deploy delete-account
// Required server-only secrets (NEVER expose in client apps):
//   SUPABASE_URL
//   SUPABASE_ANON_KEY
//   SUPABASE_SERVICE_ROLE_KEY

import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';

Deno.serve(async (req: Request) => {
  if (req.method !== 'POST') {
    return jsonResponse({ error: 'Method not allowed' }, 405);
  }

  const authHeader = req.headers.get('Authorization');
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return jsonResponse({ error: 'Missing or invalid authorization header' }, 401);
  }

  const supabaseUrl = Deno.env.get('SUPABASE_URL');
  const anonKey = Deno.env.get('SUPABASE_ANON_KEY');
  const serviceRoleKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY');

  if (!supabaseUrl || !anonKey || !serviceRoleKey) {
    return jsonResponse({ error: 'Server configuration incomplete' }, 500);
  }

  // Verify the caller's session strictly on the server (never trust client-supplied user IDs).
  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { autoRefreshToken: false, persistSession: false },
  });

  const {
    data: { user },
    error: authError,
  } = await userClient.auth.getUser();

  if (authError || !user) {
    return jsonResponse({ error: 'Invalid or expired session' }, 401);
  }

  const adminClient = createClient(supabaseUrl, serviceRoleKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  try {
    // Defense-in-depth cleanup before deleting auth.users (which also cascades via FK).
    await adminClient.from('messages').delete().eq('user_id', user.id);
    await adminClient.from('conversations').delete().eq('user_id', user.id);

    // Future hook: remove uploaded user files/avatars in Storage owned by user.id.
    // const { data: files } = await adminClient.storage.from('avatars').list(user.id);
    // if (files?.length) {
    //   await adminClient.storage.from('avatars').remove(files.map((f) => `${user.id}/${f.name}`));
    // }

    // Deleting auth.users cascades to public.profiles, conversations, and messages via ON DELETE CASCADE.
    const { error: deleteError } = await adminClient.auth.admin.deleteUser(user.id);
    if (deleteError) {
      return jsonResponse({ error: 'Failed to delete account' }, 500);
    }

    return jsonResponse({ deleted: true }, 200);
  } catch {
    return jsonResponse({ error: 'Account deletion failed' }, 500);
  }
});

function jsonResponse(body: Record<string, unknown>, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}
