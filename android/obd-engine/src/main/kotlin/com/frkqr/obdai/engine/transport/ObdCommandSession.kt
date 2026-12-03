package com.frkqr.obdai.engine.transport

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.nio.charset.StandardCharsets

class ObdCommandSession(
    private val transport: ObdByteTransport,
    private val defaultTimeoutMs: Long = 2_500L,
    private val maxResponseBytes: Int = 8_192,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val commandMutex = Mutex()

    suspend fun execute(
        rawCommand: String,
        timeoutMs: Long = defaultTimeoutMs
    ): ObdCommandResponse = commandMutex.withLock {
        val sanitizedCommand = sanitizeOutboundCommand(rawCommand)
        require(sanitizedCommand.isNotEmpty()) { "OBD command cannot be blank." }

        val startedAt = clockMillis()
        val outboundBytes = "$sanitizedCommand\r".toByteArray(StandardCharsets.US_ASCII)

        val accumulator = StringBuilder()
        var overflowTriggered = false

        val timedOut = coroutineScope {
            val rxQueue = Channel<ByteArray>(Channel.UNLIMITED)
            val collectorJob = launch(start = CoroutineStart.UNDISPATCHED) {
                transport.incomingChunks.collect { chunk ->
                    rxQueue.trySend(chunk)
                }
            }

            try {
                transport.write(outboundBytes)
                withTimeout(timeoutMs) {
                    while (true) {
                        val chunk = rxQueue.receive()
                        val decoded = String(chunk, StandardCharsets.US_ASCII)
                        if (accumulator.length + decoded.length > maxResponseBytes) {
                            val remaining = (maxResponseBytes - accumulator.length).coerceAtLeast(0)
                            accumulator.append(decoded.substring(0, remaining))
                            overflowTriggered = true
                            break
                        } else {
                            accumulator.append(decoded)
                            if (accumulator.indexOf('>') >= 0) {
                                break
                            }
                        }
                    }
                }
                false
            } catch (_: TimeoutCancellationException) {
                true
            } finally {
                collectorJob.cancel()
                rxQueue.close()
            }
        }

        val elapsed = (clockMillis() - startedAt).coerceAtLeast(0L)
        val rawTranscript = accumulator.toString()

        if (overflowTriggered) {
            return@withLock ObdCommandResponse(
                command = sanitizedCommand,
                status = ObdResponseStatus.OVERFLOW_GUARD_TRIGGERED,
                lines = emptyList(),
                rawTranscript = rawTranscript,
                elapsedMillis = elapsed
            )
        }

        if (timedOut) {
            return@withLock ObdCommandResponse(
                command = sanitizedCommand,
                status = ObdResponseStatus.TIMEOUT,
                lines = extractCleanLines(rawTranscript, sanitizedCommand),
                rawTranscript = rawTranscript,
                elapsedMillis = elapsed
            )
        }

        val beforePrompt = rawTranscript.substringBefore('>')
        val cleanedLines = extractCleanLines(beforePrompt, sanitizedCommand)
        val status = classifyLinesStatus(cleanedLines)

        ObdCommandResponse(
            command = sanitizedCommand,
            status = status,
            lines = cleanedLines,
            rawTranscript = rawTranscript,
            elapsedMillis = elapsed
        )
    }

    internal fun sanitizeOutboundCommand(rawCommand: String): String {
        val sb = StringBuilder(rawCommand.length)
        for (ch in rawCommand.trim()) {
            val code = ch.code
            if (code in 32..126 && ch != '\r' && ch != '\n' && ch != ';') {
                sb.append(ch.uppercaseChar())
            }
        }
        return sb.toString().trim()
    }

    internal fun extractCleanLines(rawText: String, sentCommand: String): List<String> {
        val normalized = rawText.replace('\r', '\n')
        val result = mutableListOf<String>()
        for (rawLine in normalized.split('\n')) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val upper = line.uppercase()
            if (upper == sentCommand) continue
            if (upper.startsWith("SEARCHING")) continue
            if (upper.startsWith("BUS INIT")) continue
            result.add(upper)
        }
        return result
    }

    internal fun classifyLinesStatus(lines: List<String>): ObdResponseStatus {
        if (lines.isEmpty()) return ObdResponseStatus.NO_DATA
        for (line in lines) {
            if (line == "?" || line.contains("SYNTAX ERROR")) return ObdResponseStatus.SYNTAX_ERROR
            if (line.contains("UNABLE TO CONNECT")) return ObdResponseStatus.UNABLE_TO_CONNECT
            if (line.contains("CAN ERROR") || line.contains("BUS ERROR")) return ObdResponseStatus.CAN_ERROR
            if (line.contains("BUFFER FULL")) return ObdResponseStatus.BUFFER_FULL
            if (line == "STOPPED") return ObdResponseStatus.STOPPED
        }
        val onlyNoData = lines.all { it == "NO DATA" }
        return if (onlyNoData) ObdResponseStatus.NO_DATA else ObdResponseStatus.OK
    }
}
