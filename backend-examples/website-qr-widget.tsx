/**
 * Example React Component: Dual-QR (SMS + WhatsApp) Reverse-OTP Verification Widget
 * Requires: `npm install qrcode`
 */
import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';

export function ReverseOtpWidget({ mobileNumber }: { mobileNumber: string }) {
  const [session, setSession] = useState<{
    code: string;
    smsUri: string;
    waUrl: string;
    smsQr: string;
    waQr: string;
  } | null>(null);
  const [verified, setVerified] = useState(false);

  const startVerification = async () => {
    const res = await fetch('/v1/otp/start', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ mobileNumber }),
    });
    const data = await res.json();
    if (!data.success) return;

    const [smsQr, waQr] = await Promise.all([
      QRCode.toDataURL(data.qrPayload, { width: 180 }),
      QRCode.toDataURL(data.waUrl, { width: 180 }),
    ]);
    setSession({ code: data.code, smsUri: data.smsUri, waUrl: data.waUrl, smsQr, waQr });
  };

  useEffect(() => {
    if (!session || verified) return;
    const timer = setInterval(async () => {
      const res = await fetch(`/v1/otp/status?code=${encodeURIComponent(session.code)}`);
      const data = await res.json();
      if (data.verified) {
        setVerified(true);
        clearInterval(timer);
      }
    }, 3000);
    return () => clearInterval(timer);
  }, [session, verified]);

  if (verified) return <div>✓ Mobile Number Verified!</div>;

  if (!session) {
    return (
      <button type="button" onClick={startVerification}>
        Verify {mobileNumber}
      </button>
    );
  }

  return (
    <div style={{ display: 'flex', gap: '16px' }}>
      <div>
        <img src={session.smsQr} alt="SMS QR" />
        <a href={session.smsUri}>Send SMS</a>
      </div>
      <div>
        <img src={session.waQr} alt="WhatsApp QR" />
        <a href={session.waUrl} target="_blank" rel="noreferrer">Send via WhatsApp</a>
      </div>
    </div>
  );
}
