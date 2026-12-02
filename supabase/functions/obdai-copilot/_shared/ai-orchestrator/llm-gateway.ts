export type LlmProviderId =
  | 'gemini'
  | 'claude'
  | 'openai'
  | 'deepseek'
  | 'qwen'
  | 'minimax'
  | 'openrouter';

export interface ToolFunctionDefinition {
  readonly name: string;
  readonly description: string;
  readonly parameters: Readonly<Record<string, unknown>>;
}

export interface LlmToolCall {
  readonly id: string;
  readonly name: string;
  readonly argumentsJson: string;
  readonly extraContent?: Readonly<Record<string, unknown>>;
}

export interface VisionAttachment {
  readonly mediaType: 'image/jpeg' | 'image/png' | 'image/webp';
  readonly base64Data: string;
}

export type ChatMessage =
  | {
      readonly role: 'system';
      readonly content: string;
    }
  | {
      readonly role: 'user';
      readonly content: string;
      readonly images?: readonly VisionAttachment[];
    }
  | {
      readonly role: 'assistant';
      readonly content: string | null;
      readonly reasoningContent?: string | null;
      readonly extraContent?: Readonly<Record<string, unknown>>;
      readonly toolCalls?: readonly LlmToolCall[];
    }
  | {
      readonly role: 'tool';
      readonly toolCallId: string;
      readonly toolName: string;
      readonly content: string;
    };

export interface ProviderEndpointSpec {
  readonly provider: LlmProviderId;
  readonly protocol: 'openai_compatible' | 'anthropic_messages';
  readonly endpointUrl: string;
  readonly defaultModel: string;
  readonly supportsVisionByDefault: boolean;
}

export const PROVIDER_SPECS: Readonly<Record<LlmProviderId, ProviderEndpointSpec>> = {
  gemini: {
    provider: 'gemini',
    protocol: 'openai_compatible',
    endpointUrl: 'https://generativelanguage.googleapis.com/v1beta/openai/chat/completions',
    defaultModel: 'gemini-2.5-pro',
    supportsVisionByDefault: true
  },
  claude: {
    provider: 'claude',
    protocol: 'anthropic_messages',
    endpointUrl: 'https://api.anthropic.com/v1/messages',
    defaultModel: 'claude-sonnet-4-20250514',
    supportsVisionByDefault: true
  },
  openai: {
    provider: 'openai',
    protocol: 'openai_compatible',
    endpointUrl: 'https://api.openai.com/v1/chat/completions',
    defaultModel: 'gpt-4.1',
    supportsVisionByDefault: true
  },
  deepseek: {
    provider: 'deepseek',
    protocol: 'openai_compatible',
    endpointUrl: 'https://api.deepseek.com/chat/completions',
    defaultModel: 'deepseek-chat',
    supportsVisionByDefault: false
  },
  qwen: {
    provider: 'qwen',
    protocol: 'openai_compatible',
    endpointUrl: 'https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions',
    defaultModel: 'qwen-plus',
    supportsVisionByDefault: false
  },
  minimax: {
    provider: 'minimax',
    protocol: 'openai_compatible',
    endpointUrl: 'https://api.minimax.io/v1/chat/completions',
    defaultModel: 'MiniMax-M3.1-Flash',
    supportsVisionByDefault: false
  },
  openrouter: {
    provider: 'openrouter',
    protocol: 'openai_compatible',
    endpointUrl: 'https://openrouter.ai/api/v1/chat/completions',
    defaultModel: 'openrouter/auto',
    supportsVisionByDefault: true
  }
};

export function supportsVisionForModel(provider: LlmProviderId, modelName: string): boolean {
  const lower = modelName.trim().toLowerCase();
  if (provider === 'qwen') {
    return lower.includes('vl') || lower.includes('omni');
  }
  if (provider === 'deepseek') {
    return lower.includes('vl');
  }
  if (provider === 'minimax') {
    return lower.includes('vl') || lower.includes('01');
  }
  return PROVIDER_SPECS[provider].supportsVisionByDefault;
}

/**
 * Anthropic /v1/messages requires max_tokens in the HTTP request schema.
 * Per architecture governance, never impose arbitrary low business constants (e.g. 4000);
 * dynamically assign the safe ceiling supported by the target Claude generation.
 */
export function resolveAnthropicMaxOutputCeiling(modelName: string): number {
  const lower = modelName.trim().toLowerCase();
  if (
    lower.includes('claude-3-7') ||
    lower.includes('claude-4') ||
    lower.includes('sonnet-4') ||
    lower.includes('opus-4')
  ) {
    return 64000;
  }
  return 8192;
}

export type NormalizedFinishReason =
  | 'stop'
  | 'tool_calls'
  | 'length_truncated'
  | 'content_filter'
  | 'unknown';

export interface LlmTurnUsage {
  readonly promptTokens: number;
  readonly completionTokens: number;
  readonly totalTokens: number;
}

export interface LlmSingleTurnResult {
  readonly content: string | null;
  readonly reasoningContent: string | null;
  readonly extraContent?: Readonly<Record<string, unknown>>;
  readonly toolCalls: readonly LlmToolCall[];
  readonly finishReason: NormalizedFinishReason;
  readonly rawProviderFinishReason: string;
  readonly usage: LlmTurnUsage;
  readonly continuationSegmentsCount: number;
}

export interface InvokeLlmParams {
  readonly provider: LlmProviderId;
  readonly apiKey: string;
  readonly model?: string | null;
  readonly messages: readonly ChatMessage[];
  readonly tools?: readonly ToolFunctionDefinition[];
  readonly fetchImpl?: typeof fetch;
  readonly maxTruncationContinuations?: number;
}

function mapOpenAiFinishReason(raw: string | null | undefined, hasTools: boolean): NormalizedFinishReason {
  if (hasTools || raw === 'tool_calls') return 'tool_calls';
  if (raw === 'stop' || raw === 'eos') return 'stop';
  if (raw === 'length' || raw === 'max_tokens') return 'length_truncated';
  if (raw === 'content_filter') return 'content_filter';
  return 'unknown';
}

function mapAnthropicStopReason(raw: string | null | undefined, hasTools: boolean): NormalizedFinishReason {
  if (hasTools || raw === 'tool_use') return 'tool_calls';
  if (raw === 'end_turn' || raw === 'stop_sequence') return 'stop';
  if (raw === 'max_tokens') return 'length_truncated';
  return 'unknown';
}

function buildOpenAiPayload(
  provider: LlmProviderId,
  model: string,
  messages: readonly ChatMessage[],
  tools: readonly ToolFunctionDefinition[] | undefined
): Record<string, unknown> {
  const visionAllowed = supportsVisionForModel(provider, model);

  const formattedMessages = messages.map((msg) => {
    if (msg.role === 'system') {
      return { role: 'system', content: msg.content };
    }
    if (msg.role === 'user') {
      if (visionAllowed && msg.images && msg.images.length > 0) {
        const parts: Record<string, unknown>[] = [{ type: 'text', text: msg.content }];
        for (const img of msg.images) {
          parts.push({
            type: 'image_url',
            image_url: { url: `data:${img.mediaType};base64,${img.base64Data}` }
          });
        }
        return { role: 'user', content: parts };
      }
      return { role: 'user', content: msg.content };
    }
    if (msg.role === 'assistant') {
      const assistantObj: Record<string, unknown> = {
        role: 'assistant',
        content: msg.content ?? ''
      };
      if (msg.reasoningContent) {
        assistantObj['reasoning_content'] = msg.reasoningContent;
      }
      if (msg.extraContent) {
        assistantObj['extra_content'] = msg.extraContent;
      }
      if (msg.toolCalls && msg.toolCalls.length > 0) {
        assistantObj['tool_calls'] = msg.toolCalls.map((tc) => {
          const callEntry: Record<string, unknown> = {
            id: tc.id,
            type: 'function',
            function: {
              name: tc.name,
              arguments: tc.argumentsJson
            }
          };
          if (tc.extraContent) {
            callEntry['extra_content'] = tc.extraContent;
          }
          return callEntry;
        });
      }
      return assistantObj;
    }
    return {
      role: 'tool',
      tool_call_id: msg.toolCallId,
      name: msg.toolName,
      content: msg.content
    };
  });

  // Note: max_tokens / max_completion_tokens intentionally OMITTED so provider never truncates artificially
  const payload: Record<string, unknown> = {
    model,
    messages: formattedMessages
  };

  if (tools && tools.length > 0) {
    payload['tools'] = tools.map((t) => ({
      type: 'function',
      function: {
        name: t.name,
        description: t.description,
        parameters: t.parameters
      }
    }));
    payload['tool_choice'] = 'auto';
  }

  return payload;
}

function buildAnthropicPayload(
  model: string,
  messages: readonly ChatMessage[],
  tools: readonly ToolFunctionDefinition[] | undefined
): Record<string, unknown> {
  const systemChunks: string[] = [];
  const anthropicMessages: Record<string, unknown>[] = [];

  for (const msg of messages) {
    if (msg.role === 'system') {
      systemChunks.push(msg.content);
      continue;
    }
    if (msg.role === 'user') {
      const blocks: Record<string, unknown>[] = [];
      if (msg.images && msg.images.length > 0) {
        for (const img of msg.images) {
          blocks.push({
            type: 'image',
            source: {
              type: 'base64',
              media_type: img.mediaType,
              data: img.base64Data
            }
          });
        }
      }
      blocks.push({ type: 'text', text: msg.content });
      anthropicMessages.push({ role: 'user', content: blocks });
      continue;
    }
    if (msg.role === 'assistant') {
      const blocks: Record<string, unknown>[] = [];
      if (msg.content && msg.content.length > 0) {
        blocks.push({ type: 'text', text: msg.content });
      }
      if (msg.toolCalls && msg.toolCalls.length > 0) {
        for (const tc of msg.toolCalls) {
          let parsedInput: unknown = {};
          try {
            parsedInput = JSON.parse(tc.argumentsJson);
          } catch {
            parsedInput = {};
          }
          blocks.push({
            type: 'tool_use',
            id: tc.id,
            name: tc.name,
            input: parsedInput
          });
        }
      }
      anthropicMessages.push({ role: 'assistant', content: blocks });
      continue;
    }
    // Tool result in Anthropic merges into a user turn with tool_result block
    anthropicMessages.push({
      role: 'user',
      content: [
        {
          type: 'tool_result',
          tool_use_id: msg.toolCallId,
          content: msg.content
        }
      ]
    });
  }

  const payload: Record<string, unknown> = {
    model,
    max_tokens: resolveAnthropicMaxOutputCeiling(model),
    messages: anthropicMessages
  };

  if (systemChunks.length > 0) {
    payload['system'] = systemChunks.join('\n\n');
  }

  if (tools && tools.length > 0) {
    payload['tools'] = tools.map((t) => ({
      name: t.name,
      description: t.description,
      input_schema: t.parameters
    }));
  }

  return payload;
}

async function executeSingleHttpTurn(
  spec: ProviderEndpointSpec,
  apiKey: string,
  model: string,
  messages: readonly ChatMessage[],
  tools: readonly ToolFunctionDefinition[] | undefined,
  fetchFn: typeof fetch
): Promise<Omit<LlmSingleTurnResult, 'continuationSegmentsCount'>> {
  if (spec.protocol === 'anthropic_messages') {
    const body = buildAnthropicPayload(model, messages, tools);
    const resp = await fetchFn(spec.endpointUrl, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        'x-api-key': apiKey,
        'anthropic-version': '2023-06-01'
      },
      body: JSON.stringify(body)
    });

    if (!resp.ok) {
      const errBody = await resp.text();
      throw new Error(`LLM_HTTP_ERROR:${spec.provider}:${resp.status}:${errBody.slice(0, 300)}`);
    }

    const data = (await resp.json()) as {
      content?: Array<{
        type: string;
        text?: string;
        thinking?: string;
        id?: string;
        name?: string;
        input?: unknown;
      }>;
      stop_reason?: string | null;
      usage?: { input_tokens?: number; output_tokens?: number };
    };

    const textSegments: string[] = [];
    const thinkingSegments: string[] = [];
    const toolCalls: LlmToolCall[] = [];

    for (const block of data.content ?? []) {
      if (block.type === 'text' && typeof block.text === 'string') {
        textSegments.push(block.text);
      } else if (block.type === 'thinking' && typeof block.thinking === 'string') {
        thinkingSegments.push(block.thinking);
      } else if (block.type === 'tool_use' && block.id && block.name) {
        toolCalls.push({
          id: block.id,
          name: block.name,
          argumentsJson: JSON.stringify(block.input ?? {})
        });
      }
    }

    const promptTokens = data.usage?.input_tokens ?? 0;
    const completionTokens = data.usage?.output_tokens ?? 0;
    const rawReason = data.stop_reason ?? 'unknown';

    return {
      content: textSegments.length > 0 ? textSegments.join('') : null,
      reasoningContent: thinkingSegments.length > 0 ? thinkingSegments.join('\n') : null,
      toolCalls,
      finishReason: mapAnthropicStopReason(rawReason, toolCalls.length > 0),
      rawProviderFinishReason: rawReason,
      usage: {
        promptTokens,
        completionTokens,
        totalTokens: promptTokens + completionTokens
      }
    };
  }

  // OpenAI-compatible protocol (Gemini, OpenAI, DeepSeek, Qwen DashScope, MiniMax, OpenRouter)
  const body = buildOpenAiPayload(spec.provider, model, messages, tools);
  const resp = await fetchFn(spec.endpointUrl, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      authorization: `Bearer ${apiKey}`
    },
    body: JSON.stringify(body)
  });

  if (!resp.ok) {
    const errBody = await resp.text();
    throw new Error(`LLM_HTTP_ERROR:${spec.provider}:${resp.status}:${errBody.slice(0, 300)}`);
  }

  const data = (await resp.json()) as {
    choices?: Array<{
      finish_reason?: string | null;
      message?: {
        content?: string | null;
        reasoning_content?: string | null;
        extra_content?: Readonly<Record<string, unknown>>;
        tool_calls?: Array<{
          id: string;
          function: { name: string; arguments: string };
          extra_content?: Readonly<Record<string, unknown>>;
        }>;
      };
    }>;
    usage?: {
      prompt_tokens?: number;
      completion_tokens?: number;
      total_tokens?: number;
    };
  };

  const firstChoice = data.choices?.[0];
  const msg = firstChoice?.message;
  const toolCalls: LlmToolCall[] = (msg?.tool_calls ?? []).map((tc) => ({
    id: tc.id,
    name: tc.function.name,
    argumentsJson: tc.function.arguments,
    ...(tc.extra_content ? { extraContent: tc.extra_content } : {})
  }));

  const promptTokens = data.usage?.prompt_tokens ?? 0;
  const completionTokens = data.usage?.completion_tokens ?? 0;
  const totalTokens = data.usage?.total_tokens ?? promptTokens + completionTokens;
  const rawReason = firstChoice?.finish_reason ?? 'unknown';

  return {
    content: msg?.content ?? null,
    reasoningContent: msg?.reasoning_content ?? null,
    ...(msg?.extra_content ? { extraContent: msg.extra_content } : {}),
    toolCalls,
    finishReason: mapOpenAiFinishReason(rawReason, toolCalls.length > 0),
    rawProviderFinishReason: rawReason,
    usage: {
      promptTokens,
      completionTokens,
      totalTokens
    }
  };
}

/**
 * Executes an LLM turn across any of the 7 supported BYOK providers, inspecting the real
 * termination cause and performing automatic stateless continuation if the provider hits
 * a physical output token limit on narrative output without losing state or re-running tools.
 */
export async function invokeByokLlmTurn(params: InvokeLlmParams): Promise<LlmSingleTurnResult> {
  const cleanKey = params.apiKey.trim();
  if (cleanKey.length < 8) {
    throw new Error('INVALID_BYOK_API_KEY');
  }

  const spec = PROVIDER_SPECS[params.provider];
  const model = (params.model && params.model.trim().length > 0)
    ? params.model.trim()
    : spec.defaultModel;
  const fetchFn = params.fetchImpl ?? fetch;
  const maxContinuations = params.maxTruncationContinuations ?? 3;

  const initial = await executeSingleHttpTurn(
    spec,
    cleanKey,
    model,
    params.messages,
    params.tools,
    fetchFn
  );

  // If tool calls were emitted or turn ended cleanly, return immediately without continuation
  if (initial.finishReason !== 'length_truncated' || initial.toolCalls.length > 0) {
    return {
      ...initial,
      continuationSegmentsCount: 0
    };
  }

  let accumulatedText = initial.content ?? '';
  let promptSum = initial.usage.promptTokens;
  let completionSum = initial.usage.completionTokens;
  let lastFinish: NormalizedFinishReason = initial.finishReason;
  let lastRawFinish = initial.rawProviderFinishReason;
  let continuations = 0;

  let workingMessages: ChatMessage[] = [...params.messages];

  while (lastFinish === 'length_truncated' && continuations < maxContinuations) {
    continuations += 1;
    workingMessages = [
      ...workingMessages,
      {
        role: 'assistant',
        content: accumulatedText
      },
      {
        role: 'user',
        content: '[SYSTEM_CONTINUATION: Continue strictly from the exact character where output was truncated due to token ceiling, without repeating previous text.]'
      }
    ];

    const nextPart = await executeSingleHttpTurn(
      spec,
      cleanKey,
      model,
      workingMessages,
      undefined, // Tools disabled during pure text continuation to avoid duplicate side effects
      fetchFn
    );

    if (nextPart.content) {
      accumulatedText += nextPart.content;
    }
    promptSum += nextPart.usage.promptTokens;
    completionSum += nextPart.usage.completionTokens;
    lastFinish = nextPart.finishReason;
    lastRawFinish = nextPart.rawProviderFinishReason;

    if (!nextPart.content || nextPart.content.length === 0) {
      break;
    }
  }

  return {
    content: accumulatedText,
    reasoningContent: initial.reasoningContent,
    ...(initial.extraContent ? { extraContent: initial.extraContent } : {}),
    toolCalls: [],
    finishReason: lastFinish,
    rawProviderFinishReason: lastRawFinish,
    usage: {
      promptTokens: promptSum,
      completionTokens: completionSum,
      totalTokens: promptSum + completionSum
    },
    continuationSegmentsCount: continuations
  };
}
