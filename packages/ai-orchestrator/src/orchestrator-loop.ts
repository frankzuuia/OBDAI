import {
  invokeByokLlmTurn,
  supportsVisionForModel,
  PROVIDER_SPECS,
  type ChatMessage,
  type LlmProviderId,
  type LlmTurnUsage,
  type VisionAttachment
} from './llm-gateway.js';
import { OBDAI_COPILOT_TOOLS, buildQuantumMechanicSystemPrompt } from './copilot-catalog.js';
import {
  executeCopilotToolCall,
  type SideEffectArtifacts,
  type ToolExecutionRuntimeConfig
} from './copilot-tools.js';

export { buildQuantumMechanicSystemPrompt } from './copilot-catalog.js';

export interface RunCopilotSessionParams {
  readonly provider: LlmProviderId;
  readonly apiKey: string;
  readonly model?: string | null;
  readonly locale?: string;
  readonly conversationHistory?: readonly ChatMessage[];
  readonly userPrompt: string;
  readonly telemetryContextJson?: Readonly<Record<string, unknown>> | null;
  readonly images?: readonly VisionAttachment[];
  readonly toolRuntime: ToolExecutionRuntimeConfig;
  readonly maxToolRounds?: number;
  readonly fetchImpl?: typeof fetch;
}

export interface CopilotSessionResponse {
  readonly answerText: string;
  readonly providerUsed: LlmProviderId;
  readonly modelUsed: string;
  readonly visionSupported: boolean;
  readonly toolCallsExecuted: readonly string[];
  readonly artifacts: SideEffectArtifacts;
  readonly totalUsage: LlmTurnUsage;
  readonly truncationContinuations: number;
  readonly updatedMessages: readonly ChatMessage[];
}

export async function runObdAiCopilotOrchestrator(
  params: RunCopilotSessionParams
): Promise<CopilotSessionResponse> {
  const trimmedModel = params.model ? params.model.trim() : '';
  const effectiveModel =
    trimmedModel.length > 0 ? trimmedModel : PROVIDER_SPECS[params.provider].defaultModel;

  const visionSupported = supportsVisionForModel(params.provider, effectiveModel);
  const maxRounds = Math.min(Math.max(params.maxToolRounds ?? 6, 1), 12);

  const systemPrompt = buildQuantumMechanicSystemPrompt(params.locale ?? 'es-MX');

  const contextualizedUserText = params.telemetryContextJson
    ? `${params.userPrompt}\n\n[OBD_RAW_CONTEXT_JSON]\n${JSON.stringify(params.telemetryContextJson)}`
    : params.userPrompt;

  const messages: ChatMessage[] = [
    { role: 'system', content: systemPrompt },
    ...(params.conversationHistory ?? []).filter((m) => m.role !== 'system'),
    {
      role: 'user',
      content: contextualizedUserText,
      ...(params.images && params.images.length > 0 ? { images: params.images } : {})
    }
  ];

  const artifacts: SideEffectArtifacts = {};
  const toolCallsExecuted: string[] = [];
  let promptTokens = 0;
  let completionTokens = 0;
  let truncationContinuations = 0;
  let finalAnswerText = '';

  for (let round = 0; round < maxRounds; round += 1) {
    const turn = await invokeByokLlmTurn({
      provider: params.provider,
      apiKey: params.apiKey,
      model: effectiveModel,
      messages,
      tools: OBDAI_COPILOT_TOOLS,
      fetchImpl: params.fetchImpl
    });

    promptTokens += turn.usage.promptTokens;
    completionTokens += turn.usage.completionTokens;
    truncationContinuations += turn.continuationSegmentsCount;

    messages.push({
      role: 'assistant',
      content: turn.content,
      reasoningContent: turn.reasoningContent,
      ...(turn.extraContent ? { extraContent: turn.extraContent } : {}),
      ...(turn.toolCalls.length > 0 ? { toolCalls: turn.toolCalls } : {})
    });

    if (turn.toolCalls.length === 0) {
      finalAnswerText = turn.content ?? '';
      break;
    }

    for (const call of turn.toolCalls) {
      toolCallsExecuted.push(call.name);
      const toolOutput = await executeCopilotToolCall(
        call.name,
        call.argumentsJson,
        params.toolRuntime,
        artifacts
      );
      messages.push({
        role: 'tool',
        toolCallId: call.id,
        toolName: call.name,
        content: toolOutput
      });
    }
  }

  return {
    answerText: finalAnswerText,
    providerUsed: params.provider,
    modelUsed: effectiveModel,
    visionSupported,
    toolCallsExecuted,
    artifacts,
    totalUsage: {
      promptTokens,
      completionTokens,
      totalTokens: promptTokens + completionTokens
    },
    truncationContinuations,
    updatedMessages: messages.slice(1)
  };
}
