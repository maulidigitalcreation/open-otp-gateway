/**
 * Example Cloudflare Worker + D1 Backend for Reverse-OTP Verification
 * Pairs with the Open OTP Gateway Android App.
 */

export interface Env {
  DB: D1Database;
  BOT_WEBHOOK_SECRET: string; // Set via: npx wrangler secret put BOT_WEBHOOK_SECRET
  RECEIVER_PHONE_E164: string; // e.g. "+15550100000" or "+919876543210" (gateway SIM number)
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const headers = {
      'Content-Type': 'application/json',
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    };

    if (request.method === 'OPTIONS') {
      return new Response(null, { status: 204, headers });
    }

    await env.DB.prepare(`
      CREATE TABLE IF NOT EXISTS otp_verifications (
        code TEXT PRIMARY KEY,
        mobile_number TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'PENDING',
        expires_at INTEGER NOT NULL,
        verified_at TEXT
      )
    `).run();

    // 1. POST /v1/otp/start — Website requests a new Reverse-OTP code & QR payload
    if (url.pathname === '/v1/otp/start' && request.method === 'POST') {
      const body = (await request.json().catch(() => ({}))) as { mobileNumber?: string };
      const mobile = String(body.mobileNumber || '').replace(/\D/g, '');
      if (mobile.length < 7 || mobile.length > 15) {
        return new Response(JSON.stringify({ success: false, error: 'Invalid phone number' }), { status: 400, headers });
      }

      const receiverDigits = String(env.RECEIVER_PHONE_E164 || '').replace(/\D/g, '');
      const code = `OTP-${Math.floor(100000 + Math.random() * 900000)}`;
      const expiresAt = Date.now() + 10 * 60 * 1000;

      await env.DB.prepare(
        `INSERT INTO otp_verifications (code, mobile_number, status, expires_at) VALUES (?, ?, 'PENDING', ?)`
      ).bind(code, mobile, expiresAt).run();

      const smsBody = `VERIFY ${code}`;
      return new Response(JSON.stringify({
        success: true,
        code,
        receiverNumber: `+${receiverDigits}`,
        smsBody,
        smsUri: `sms:+${receiverDigits}?body=${encodeURIComponent(smsBody)}`,
        waUrl: `https://wa.me/${receiverDigits}?text=${encodeURIComponent(smsBody)}`,
        qrPayload: `SMSTO:+${receiverDigits}:${smsBody}`,
      }), { status: 200, headers });
    }

    // 2. POST /v1/otp/verify — Called by the Open OTP Gateway Android App
    if (url.pathname === '/v1/otp/verify' && request.method === 'POST') {
      const auth = request.headers.get('Authorization') || '';
      const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
      if (!env.BOT_WEBHOOK_SECRET || token !== env.BOT_WEBHOOK_SECRET) {
        return new Response(JSON.stringify({ success: false, error: 'Unauthorized' }), { status: 401, headers });
      }

      const body = (await request.json().catch(() => ({}))) as {
        senderNumber?: string;
        code?: string;
        message?: string;
      };
      const senderDigits = String(body.senderNumber || '').replace(/\D/g, '');
      const codeMatch = String(body.code || body.message || '').match(/OTP-\d{6}/i);
      if (!codeMatch || senderDigits.length < 7) {
        return new Response(JSON.stringify({ success: false, error: 'Invalid payload' }), { status: 400, headers });
      }

      const code = codeMatch[0].toUpperCase();
      const row = (await env.DB.prepare('SELECT * FROM otp_verifications WHERE code = ? LIMIT 1')
        .bind(code).first()) as any;

      if (!row) return new Response(JSON.stringify({ success: false, error: 'Not found' }), { status: 404, headers });
      if (row.status === 'VERIFIED') return new Response(JSON.stringify({ success: false, error: 'Already used' }), { status: 409, headers });
      if (Date.now() > Number(row.expires_at)) return new Response(JSON.stringify({ success: false, error: 'Expired' }), { status: 410, headers });
      const expected = String(row.mobile_number);
      if (senderDigits !== expected && !senderDigits.endsWith(expected) && !expected.endsWith(senderDigits)) {
        return new Response(JSON.stringify({ success: false, error: 'Number mismatch' }), { status: 403, headers });
      }

      await env.DB.prepare(
        `UPDATE otp_verifications SET status = 'VERIFIED', verified_at = CURRENT_TIMESTAMP WHERE code = ?`
      ).bind(code).run();

      return new Response(JSON.stringify({ success: true, verified: true, code }), { status: 200, headers });
    }

    // 3. GET /v1/otp/status?code=OTP-XXXXXX — Website polls this every 3 seconds
    if (url.pathname === '/v1/otp/status' && request.method === 'GET') {
      const code = String(url.searchParams.get('code') || '').trim().toUpperCase();
      const row = (await env.DB.prepare('SELECT status, expires_at FROM otp_verifications WHERE code = ? LIMIT 1')
        .bind(code).first()) as any;
      if (!row) return new Response(JSON.stringify({ verified: false, expired: true }), { status: 200, headers });
      return new Response(JSON.stringify({
        verified: row.status === 'VERIFIED',
        expired: row.status !== 'VERIFIED' && Date.now() > Number(row.expires_at),
      }), { status: 200, headers });
    }

    return new Response('Not Found', { status: 404 });
  },
};
