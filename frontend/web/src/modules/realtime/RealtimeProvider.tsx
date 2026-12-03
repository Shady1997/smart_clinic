import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Client } from '@stomp/stompjs';
import { useQueryClient } from '@tanstack/react-query';
import { useAuth } from '@/modules/auth/AuthContext';
import { refreshAccessToken } from '@/services/api';
import { tokenStore } from '@/services/tokenStore';
import { beep } from './beep';

export interface ChatEvent { event: 'MESSAGE' | 'SESSION'; sessionId: string; status: string; muted: boolean; messageId?: string }
type Listener = (e: ChatEvent) => void;

interface RealtimeValue { connected: boolean; onChat: (fn: Listener) => () => void }
const RealtimeContext = createContext<RealtimeValue>({ connected: false, onChat: () => () => undefined });

/**
 * One STOMP connection per signed-in user. Events are tiny "something changed" signals; the app then
 * refetches through the API. If the socket drops, polling fallbacks and reconnect-refetch keep data correct.
 */
export function RealtimeProvider({ children }: { children: ReactNode }) {
  const { status } = useAuth();
  const qc = useQueryClient();
  const [connected, setConnected] = useState(false);
  const listeners = useRef(new Set<Listener>());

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
      },
      onWebSocketClose: () => setConnected(false),
      onStompError: () => setConnected(false),
    });
    client.activate();
    return () => { void client.deactivate(); setConnected(false); };
  }, [status, qc]);

  const value = useMemo<RealtimeValue>(() => ({
    connected,
    onChat: (fn) => { listeners.current.add(fn); return () => { listeners.current.delete(fn); }; },
  }), [connected]);

  return <RealtimeContext.Provider value={value}>{children}</RealtimeContext.Provider>;
}

export const useRealtime = () => useContext(RealtimeContext);
