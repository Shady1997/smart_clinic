export type { ChatMessage, ChatOffer, ChatRequestResult, ChatSession, ChatSessionView, ChatSettings, ChatAttachment } from '@/types/api';
export interface ChatBlockLike { id: string; patientId: string; reason?: string; createdAt: string }
