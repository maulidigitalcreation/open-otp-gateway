/**
 * Example Node.js (Express) Backend for Reverse-OTP Verification
 * No Cloudflare required — works on any VPS, Render, Railway, or EC2.
 */

const express = require('express');
const app = express();
app.use(express.json());

const BOT_WEBHOOK_SECRET = process.env.BOT_WEBHOOK_SECRET || 'change_me_to_a_long_random_secret';
const RECEIVER_PHONE_DIGITS = String(process.env.RECEIVER_PHONE_E164 || '15550100000').replace(/\D/g, '');

// In-memory store (use Redis / PostgreSQL / SQLite in production)
const pendingOtps = new Map();

// 1. Website starts verification
app.post('/v1/otp/start', (req, res) => {
  const mobile = String(req.body?.mobileNumber || '').replace(/\D/g, '');
  if (mobile.length < 7 || mobile.length > 15) return res.status(400).json({ error: 'Invalid phone number' });

  const code = `OTP-${Math.floor(100000 + Math.random() * 900000)}`;
  pendingOtps.set(code, { mobile, status: 'PENDING', expiresAt: Date.now() + 10 * 60 * 1000 });

  const smsBody = `VERIFY ${code}`;
  res.json({
    success: true,
    code,
    smsUri: `sms:+${RECEIVER_PHONE_DIGITS}?body=${encodeURIComponent(smsBody)}`,
    waUrl: `https://wa.me/${RECEIVER_PHONE_DIGITS}?text=${encodeURIComponent(smsBody)}`,
    qrPayload: `SMSTO:+${RECEIVER_PHONE_DIGITS}:${smsBody}`,
  });
});

// 2. Open OTP Gateway Android App posts incoming SMS / WhatsApp here
app.post('/v1/otp/verify', (req, res) => {
  const auth = req.headers.authorization || '';
  if (auth !== `Bearer ${BOT_WEBHOOK_SECRET}`) {
    return res.status(401).json({ error: 'Unauthorized' });
  }

  const senderDigits = String(req.body?.senderNumber || '').replace(/\D/g, '');
  const match = String(req.body?.code || req.body?.message || '').match(/OTP-\d{6}/i);
  if (!match || senderDigits.length < 7) return res.status(400).json({ error: 'Invalid payload' });

  const code = match[0].toUpperCase();
  const entry = pendingOtps.get(code);
  if (!entry) return res.status(404).json({ error: 'Not found' });
  if (entry.status === 'VERIFIED') return res.status(409).json({ error: 'Already used' });
  if (Date.now() > entry.expiresAt) return res.status(410).json({ error: 'Expired' });
  if (senderDigits !== entry.mobile && !senderDigits.endsWith(entry.mobile) && !entry.mobile.endsWith(senderDigits)) {
    return res.status(403).json({ error: 'Sender mismatch' });
  }

  entry.status = 'VERIFIED';
  res.json({ success: true, verified: true, code });
});

// 3. Website polls status every 3 seconds
app.get('/v1/otp/status', (req, res) => {
  const code = String(req.query.code || '').trim().toUpperCase();
  const entry = pendingOtps.get(code);
  if (!entry) return res.json({ verified: false, expired: true });
  res.json({ verified: entry.status === 'VERIFIED', expired: Date.now() > entry.expiresAt });
});

app.listen(3000, () => console.log('Reverse-OTP server listening on port 3000'));
