import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Avatar, Box, Button, Dialog, IconButton, Stack, Tooltip, Typography } from '@mui/material';
import CallEnd from '@mui/icons-material/CallEnd';
import MicOutlined from '@mui/icons-material/MicOutlined';
import MicOffOutlined from '@mui/icons-material/MicOffOutlined';
import VideocamOutlined from '@mui/icons-material/VideocamOutlined';
import VideocamOffOutlined from '@mui/icons-material/VideocamOffOutlined';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { useAuth } from '@/modules/auth/AuthContext';
import { useRealtime, type CallEvent } from '@/modules/realtime/RealtimeProvider';
import { beep } from '@/modules/realtime/beep';

type Phase = 'idle' | 'outgoing' | 'incoming' | 'connecting' | 'active';
interface IceServer { urls: string[]; username?: string; credential?: string }
interface CallValue { start: (sessionId: string, peerName?: string) => void; busy: boolean }
const Ctx = createContext<CallValue>({ start: () => undefined, busy: false });
export const useVideoCall = () => useContext(Ctx);

const RING_TIMEOUT_MS = 45_000;

/**
 * Video calls in an open urgent chat, browser to browser (WebRTC): audio and video go directly between the
 * doctor and the patient, encrypted, never through or stored on the server. The server only passes set-up
 * messages between the two (see CallService). Mounted once for the whole app so incoming calls ring anywhere.
 */
export function VideoCallProvider({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const { user, status } = useAuth();
  const { onCall } = useRealtime();
  const isPatient = user?.userType === 'PATIENT';
  const [phase, setPhase] = useState<Phase>('idle');
  const [peer, setPeer] = useState<string | undefined>();
  const [note, setNote] = useState<string | null>(null);
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const [seconds, setSeconds] = useState(0);
  const session = useRef<string | null>(null);
  const pc = useRef<RTCPeerConnection | null>(null);
  const local = useRef<MediaStream | null>(null);
  const pendingIce = useRef<RTCIceCandidateInit[]>([]);
  const startedAt = useRef<number | null>(null);
  const ringTimer = useRef<number | null>(null);
  const localVideo = useRef<HTMLVideoElement>(null);
  const remoteVideo = useRef<HTMLVideoElement>(null);
  const phaseRef = useRef<Phase>('idle');
  phaseRef.current = phase;

  const send = useCallback((sessionId: string, type: string, data?: unknown, durationSeconds?: number) =>
    api({ method: 'POST', url: isPatient ? `/me/chat/sessions/${sessionId}/call` : `/chat/sessions/${sessionId}/call`,
      data: { type, data, durationSeconds } }), [isPatient]);

  const cleanup = useCallback((message: string | null) => {
    if (ringTimer.current) window.clearTimeout(ringTimer.current);
    ringTimer.current = null;
    pc.current?.close();
    pc.current = null;
    local.current?.getTracks().forEach((tr) => tr.stop());
    local.current = null;
    pendingIce.current = [];
    startedAt.current = null;
    session.current = null;
    setMuted(false);
    setCameraOff(false);
    setSeconds(0);
    setPhase('idle');
    setNote(message);
  }, []);

  const hangUp = useCallback(() => {
    const id = session.current;
    const duration = startedAt.current ? Math.round((Date.now() - startedAt.current) / 1000) : undefined;
    if (id) void send(id, 'END', undefined, duration).catch(() => undefined);
    cleanup(null);
  }, [cleanup, send]);

  const media = async () => {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' } });
    local.current = stream;
    if (localVideo.current) localVideo.current.srcObject = stream;
    return stream;
  };

  const connection = async (sessionId: string) => {
    const servers = await api<IceServer[]>({ url: '/calls/ice-servers' }).catch(() => [] as IceServer[]);
    const c = new RTCPeerConnection({ iceServers: servers });
    c.onicecandidate = (e) => { if (e.candidate) void send(sessionId, 'ICE', e.candidate.toJSON()).catch(() => undefined); };
    c.ontrack = (e) => { if (remoteVideo.current) remoteVideo.current.srcObject = e.streams[0]; };
    c.onconnectionstatechange = () => {
      if (c.connectionState === 'connected') {
        startedAt.current ??= Date.now();
        setPhase('active');
      } else if (c.connectionState === 'failed') {
        hangUp();
        setNote(t('call.failed'));
      }
    };
    local.current?.getTracks().forEach((tr) => c.addTrack(tr, local.current!));
    pc.current = c;
    return c;
  };

  const start = useCallback(async (sessionId: string, peerName?: string) => {
    if (phaseRef.current !== 'idle') return;
    setNote(null);
    session.current = sessionId;
    setPeer(peerName);
    setPhase('outgoing');
    try {
      await media();
      await send(sessionId, 'RING');
      ringTimer.current = window.setTimeout(() => { hangUp(); setNote(t('call.noAnswer')); }, RING_TIMEOUT_MS);
    } catch (e) {
      cleanup(e instanceof DOMException ? t('call.cameraBlocked') : t('call.couldNotStart'));
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [send, cleanup, hangUp, t]);

  const accept = async () => {
    const id = session.current!;
    setPhase('connecting');
    try {
      await media();
      await connection(id);
      await send(id, 'ACCEPT');
    } catch (e) {
      void send(id, 'DECLINE').catch(() => undefined);
      cleanup(e instanceof DOMException ? t('call.cameraBlocked') : t('call.couldNotStart'));
    }
  };

  const decline = () => {
    if (session.current) void send(session.current, 'DECLINE').catch(() => undefined);
    cleanup(null);
  };

  useEffect(() => {
    if (status !== 'authenticated') return;
    return onCall(async (e: CallEvent) => {
      const mine = session.current === e.sessionId;
      try {
        switch (e.type) {
          case 'RING':
            if (phaseRef.current !== 'idle') { void send(e.sessionId, 'BUSY').catch(() => undefined); return; }
            session.current = e.sessionId;
            setPeer(e.name);
            setNote(null);
            setPhase('incoming');
            beep();
            ringTimer.current = window.setTimeout(() => cleanup(t('call.missed', { name: e.name ?? '' })), RING_TIMEOUT_MS);
            break;
          case 'ACCEPT': {
            if (!mine || phaseRef.current !== 'outgoing') return;
            if (ringTimer.current) window.clearTimeout(ringTimer.current);
            setPhase('connecting');
            const c = await connection(e.sessionId);
            const offer = await c.createOffer();
            await c.setLocalDescription(offer);
            await send(e.sessionId, 'OFFER', { type: offer.type, sdp: offer.sdp });
            break;
          }
          case 'OFFER': {
            if (!mine || !pc.current) return;
            await pc.current.setRemoteDescription(e.data as RTCSessionDescriptionInit);
            for (const c of pendingIce.current) await pc.current.addIceCandidate(c);
            pendingIce.current = [];
            const answer = await pc.current.createAnswer();
            await pc.current.setLocalDescription(answer);
            await send(e.sessionId, 'ANSWER', { type: answer.type, sdp: answer.sdp });
            break;
          }
          case 'ANSWER':
            if (!mine || !pc.current) return;
            await pc.current.setRemoteDescription(e.data as RTCSessionDescriptionInit);
            for (const c of pendingIce.current) await pc.current.addIceCandidate(c);
            pendingIce.current = [];
            break;
          case 'ICE':
            if (!mine) return;
            if (pc.current?.remoteDescription) await pc.current.addIceCandidate(e.data as RTCIceCandidateInit);
            else pendingIce.current.push(e.data as RTCIceCandidateInit);
            break;
          case 'DECLINE': if (mine) cleanup(t('call.declined', { name: e.name ?? '' })); break;
          case 'BUSY': if (mine) cleanup(t('call.busy', { name: e.name ?? '' })); break;
          case 'END': if (mine) cleanup(phaseRef.current === 'incoming' ? t('call.missed', { name: e.name ?? '' }) : t('call.ended')); break;
          default: break;
        }
      } catch {
        if (mine) hangUp();
      }
    });
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [status, onCall, send, cleanup, hangUp, t]);

  // Re-attach streams when the dialog's video elements mount.
  useEffect(() => {
    if (localVideo.current && local.current) localVideo.current.srcObject = local.current;
  }, [phase]);

  useEffect(() => {
    if (phase !== 'active') return;
    const id = window.setInterval(() => setSeconds(startedAt.current ? Math.round((Date.now() - startedAt.current) / 1000) : 0), 1000);
    return () => window.clearInterval(id);
  }, [phase]);

  // Leaving the page ends the call.
  useEffect(() => {
    const bye = () => { if (session.current && phaseRef.current !== 'idle') hangUp(); };
    window.addEventListener('pagehide', bye);
    return () => window.removeEventListener('pagehide', bye);
  }, [hangUp]);

  const toggleMic = () => { local.current?.getAudioTracks().forEach((tr) => { tr.enabled = muted; }); setMuted((m) => !m); };
  const toggleCamera = () => { local.current?.getVideoTracks().forEach((tr) => { tr.enabled = cameraOff; }); setCameraOff((c) => !c); };
  const clock = `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;

  const value = useMemo<CallValue>(() => ({ start: (id, name) => void start(id, name), busy: phase !== 'idle' }), [start, phase]);
  return (
    <Ctx.Provider value={value}>
      {children}
      <Dialog open={phase !== 'idle'} fullScreen onClose={() => undefined} aria-label={t('call.title')}
        slotProps={{ paper: { sx: { bgcolor: '#0B1220', color: '#fff' } } }}>
        <Box sx={{ position: 'relative', flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', overflow: 'hidden' }}>
          <Box component="video" ref={remoteVideo} autoPlay playsInline
            sx={{ width: '100%', height: '100%', objectFit: 'contain', display: phase === 'active' ? 'block' : 'none', bgcolor: '#000' }} />
          {phase !== 'active' && (
            <Stack spacing={2} sx={{ alignItems: 'center', textAlign: 'center', p: 3 }}>
              <Avatar sx={{ width: 96, height: 96, fontSize: 40, bgcolor: 'primary.main' }}>{(peer ?? '?').charAt(0)}</Avatar>
              <Typography variant="h3" sx={{ color: '#fff' }}>{peer}</Typography>
              <Typography sx={{ color: 'rgba(255,255,255,.8)' }}>
                {phase === 'outgoing' ? t('call.calling') : phase === 'incoming' ? t('call.incoming') : t('call.connecting')}
              </Typography>
              {phase === 'incoming' && (
                <Stack direction="row" spacing={2}>
                  <Button variant="contained" color="success" size="large" startIcon={<VideocamOutlined />} onClick={() => void accept()}>{t('call.accept')}</Button>
                  <Button variant="contained" color="error" size="large" startIcon={<CallEnd />} onClick={decline}>{t('call.decline')}</Button>
                </Stack>
              )}
            </Stack>
          )}
          <Box component="video" ref={localVideo} autoPlay playsInline muted
            sx={{ position: 'absolute', insetInlineEnd: 16, bottom: 96, width: { xs: 110, sm: 200 }, aspectRatio: '3 / 4', objectFit: 'cover',
              borderRadius: 2, border: '2px solid rgba(255,255,255,.6)', bgcolor: '#222', transform: 'scaleX(-1)',
              display: phase === 'incoming' || cameraOff ? 'none' : 'block' }} />
          {phase === 'active' && (
            <Typography sx={{ position: 'absolute', top: 16, insetInlineStart: 16, color: '#fff', bgcolor: 'rgba(0,0,0,.4)', px: 1.5, py: 0.5, borderRadius: 2 }}>
              {peer} · <bdi dir="ltr">{clock}</bdi>
            </Typography>
          )}
        </Box>
        {phase !== 'incoming' && (
          <Stack direction="row" spacing={2} sx={{ justifyContent: 'center', p: 2, bgcolor: 'rgba(0,0,0,.35)' }}>
            <Tooltip title={muted ? t('call.unmute') : t('call.mute')}>
              <IconButton onClick={toggleMic} aria-label={muted ? t('call.unmute') : t('call.mute')} sx={{ bgcolor: 'rgba(255,255,255,.15)', color: '#fff' }}>
                {muted ? <MicOffOutlined /> : <MicOutlined />}
              </IconButton>
            </Tooltip>
            <Tooltip title={cameraOff ? t('call.cameraOn') : t('call.cameraOff')}>
              <IconButton onClick={toggleCamera} aria-label={cameraOff ? t('call.cameraOn') : t('call.cameraOff')} sx={{ bgcolor: 'rgba(255,255,255,.15)', color: '#fff' }}>
                {cameraOff ? <VideocamOffOutlined /> : <VideocamOutlined />}
              </IconButton>
            </Tooltip>
            <Tooltip title={t('call.hangUp')}>
              <IconButton onClick={hangUp} aria-label={t('call.hangUp')} sx={{ bgcolor: 'error.main', color: '#fff', '&:hover': { bgcolor: 'error.dark' } }}>
                <CallEnd />
              </IconButton>
            </Tooltip>
          </Stack>
        )}
      </Dialog>
      {note && (
        <Box role="status" onClick={() => setNote(null)} sx={{ position: 'fixed', bottom: 24, insetInlineStart: '50%', transform: 'translateX(-50%)',
          bgcolor: 'grey.900', color: '#fff', px: 2, py: 1, borderRadius: 2, zIndex: 2100, cursor: 'pointer', boxShadow: 4 }}>
          {note}
        </Box>
      )}
    </Ctx.Provider>
  );
}

/** "Video call" button for an open chat. */
export function VideoCallButton({ sessionId, peerName, disabled }: { sessionId: string; peerName?: string; disabled?: boolean }) {
  const { t } = useTranslation();
  const { start, busy } = useVideoCall();
  const supported = typeof window !== 'undefined' && !!window.RTCPeerConnection && !!navigator.mediaDevices?.getUserMedia;
  if (!supported) return null;
  return (
    <Button size="small" variant="outlined" startIcon={<VideocamOutlined />} disabled={disabled || busy} onClick={() => start(sessionId, peerName)}>
      {t('call.start')}
    </Button>
  );
}
