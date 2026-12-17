import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Client } from '@stomp/stompjs';
import { useQueryClient } from '@tanstack/react-query';
import { useAuth } from '@/modules/auth/AuthContext';
import { refreshAccessToken } from '@/services/api';
import { tokenStore } from '@/services/tokenStore';
import { beep } from './beep';
import { VideoCallProvider } from '@/modules/calls/VideoCall';

export interface ChatEvent { event: 'MESSAGE' | 'SESSION'; sessionId: string; status: string; muted: boolean; messageId?: string }
type Listener = (e: ChatEvent) => void;
/** Video call set-up message from the other person in an urgent chat. */
export interface CallEvent { sessionId: string; type: string; from: 'DOCTOR' | 'PATIENT'; name?: string; data?: unknown }
type CallListener = (e: CallEvent) => void;

interface RealtimeValue { connected: boolean; error?: string; onChat: (fn: Listener) => () => void; onCall: (fn: CallListener) => () => void }
const RealtimeContext = createContext<RealtimeValue>({ connected: false, onChat: () => () => undefined, onCall: () => () => undefined });

/**
 * One STOMP connection per signed-in user. Events are tiny "something changed" signals; the app then
 * refetches through the API. If the socket drops, polling fallbacks and reconnect-refetch keep data correct.
 */
export function RealtimeProvider({ children }: { children: ReactNode }) {
  const { status } = useAuth();
  const qc = useQueryClient();
  const [connected, setConnected] = useState(false);
  // Last reason the server gave for refusing or closing the live connection (shown to staff for diagnosis).
  const [error, setError] = useState<string>();
  const listeners = useRef(new Set<Listener>());
  const callListeners = useRef(new Set<CallListener>());

  useEffect(() => {
    if (status !== 'authenticated') return;
    const proto = window.location.protocol === 'https:' ? 'wss' : 'ws';
    const client = new Client({
      brokerURL: `${proto}://${window.location.host}/ws`,
      reconnectDelay: 5000,
      heartbeatIncoming: 20000,
      heartbeatOutgoing: 20000,
      beforeConnect: async () => {
        // Always connect with a fresh access token.
        const token = (await refreshAccessToken()) ?? tokenStore.get();
        client.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {};
      },
      onConnect: () => {
        setConnected(true);
        setError(undefined);
        void qc.invalidateQueries({ queryKey: ['notifications'] });
        void qc.invalidateQueries({ queryKey: ['chat'] });
        client.subscribe('/user/queue/notifications', () => {
          void qc.invalidateQueries({ queryKey: ['notifications'] });
        });
        client.subscribe('/user/queue/followup', () => {
          void qc.invalidateQueries({ queryKey: ['followup'] });
        });
        client.subscribe('/user/queue/chat', (frame) => {
          const e = JSON.parse(frame.body) as ChatEvent;
          void qc.invalidateQueries({ queryKey: ['chat'] });
          if (e.event === 'MESSAGE' && !e.muted) beep();
          listeners.current.forEach((fn) => fn(e));
        });
        client.subscribe('/user/queue/call', (frame) => {
          const e = JSON.parse(frame.body) as CallEvent;
          callListeners.current.forEach((fn) => fn(e));
        });
      },
      onWebSocketClose: (evt: CloseEvent) => {
        setConnected(false);
        if (evt.code !== 1000) setError((e) => e ?? `socket closed (${evt.code}${evt.reason ? `: ${evt.reason}` : ''})`);
      },
      onWebSocketError: () => setError((e) => e ?? 'socket error'),
      onStompError: (frame) => {
        setConnected(false);
        const reason = frame.headers.message || frame.body || 'STOMP error';
        setError(reason);
        console.warn('[realtime] server refused the live connection:', reason, frame.body);
      },
    });
    client.activate();
    return () => { void client.deactivate(); setConnected(false); };
  }, [status, qc]);

  const value = useMemo<RealtimeValue>(() => ({
    connected,
    error,
    onChat: (fn) => { listeners.current.add(fn); return () => { listeners.current.delete(fn); }; },
    onCall: (fn) => { callListeners.current.add(fn); return () => { callListeners.current.delete(fn); }; },
  }), [connected, error]);

  return <RealtimeContext.Provider value={value}><VideoCallProvider>{children}</VideoCallProvider></RealtimeContext.Provider>;
}

export const useRealtime = () => useContext(RealtimeContext);
