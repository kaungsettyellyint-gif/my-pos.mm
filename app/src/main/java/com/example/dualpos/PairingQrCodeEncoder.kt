package com.example.dualpos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code encoder (Versions 2–5, Error Correction Level L, Byte mode).
 * Used EXCLUSIVELY for rendering the Owner POS -> Customer Display pairing QR code
 * (`mypos://pair?code=...`).
 *
 * IMPORTANT: NEVER used for Myanmar MM QR payment codes — Merchant MM QR payment ALWAYS displays
 * the exact merchant-uploaded image untouched.
 */
object PairingQrCodeEncoder {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val totalCodewords: Int,
        val ecCodewords: Int,
        val dataCodewords: Int,
        val alignmentCenter: Int
    )

    // Single-RS-block ECC-L specs from ISO/IEC 18004 Table 9
    private val SPECS = listOf(
        VersionSpec(version = 2, size = 25, totalCodewords = 44, ecCodewords = 10, dataCodewords = 34, alignmentCenter = 18),
        VersionSpec(version = 3, size = 29, totalCodewords = 70, ecCodewords = 15, dataCodewords = 55, alignmentCenter = 22),
        VersionSpec(version = 4, size = 33, totalCodewords = 100, ecCodewords = 20, dataCodewords = 80, alignmentCenter = 26),
        VersionSpec(version = 5, size = 37, totalCodewords = 134, ecCodewords = 26, dataCodewords = 108, alignmentCenter = 30)
    )

    // Format info bits for ECC Level L (01) + Mask 0 (000) -> 0x77C4 (15 bits, MSB first)
    private const val FORMAT_INFO_L_MASK0 = 0x77C4

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) {
                x = x xor 0x11D
            }
        }
        for (i in 255 until 512) {
            gfExp[i] = gfExp[i - 255]
        }
    }

    fun encode(payload: String): Array<BooleanArray> {
        val rawBytes = payload.toByteArray(Charsets.UTF_8)
        // Byte mode header (4 bits) + length (8 bits) + payload bytes + 4-bit terminator = payload.size + 2 bytes max
        val spec = SPECS.firstOrNull { rawBytes.size + 2 <= it.dataCodewords }
            ?: SPECS.last()
        val usableBytes = if (rawBytes.size + 2 <= spec.dataCodewords) {
            rawBytes
        } else {
            rawBytes.copyOf(spec.dataCodewords - 2)
        }

        val dataCodewords = buildDataCodewords(usableBytes, spec.dataCodewords)
        val ecCodewords = computeReedSolomon(dataCodewords, spec.ecCodewords)
        val allCodewords = IntArray(dataCodewords.size + ecCodewords.size)
        dataCodewords.copyInto(allCodewords, 0)
        ecCodewords.copyInto(allCodewords, dataCodewords.size)

        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val isFunction = Array(n) { BooleanArray(n) }

        placeFinderPattern(modules, isFunction, 0, 0)
        placeFinderPattern(modules, isFunction, n - 7, 0)
        placeFinderPattern(modules, isFunction, 0, n - 7)
        placeAlignmentPattern(modules, isFunction, spec.alignmentCenter, spec.alignmentCenter)

        // Timing patterns
        for (i in 8 until n - 8) {
            val dark = (i % 2 == 0)
            modules[6][i] = dark
            isFunction[6][i] = true
            modules[i][6] = dark
            isFunction[i][6] = true
        }

        // Dark module
        modules[n - 8][8] = true
        isFunction[n - 8][8] = true

        // Reserve format information areas
        reserveFormatInfo(isFunction, n)

        // Place data + EC bits in zigzag upward/downward two-column traversal, applying Mask 0 ((r + c) % 2 == 0)
        var bitIndex = 0
        val totalBits = allCodewords.size * 8
        var upward = true
        var col = n - 1
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing column
            for (step in 0 until n) {
                val row = if (upward) (n - 1 - step) else step
                for (dx in 0..1) {
                    val c = col - dx
                    if (!isFunction[row][c]) {
                        val bit = if (bitIndex < totalBits) {
                            val cw = allCodewords[bitIndex ushr 3]
                            ((cw ushr (7 - (bitIndex and 7))) and 1) == 1
                        } else {
                            false
                        }
                        val mask = ((row + c) and 1) == 0
                        modules[row][c] = bit xor mask
                        bitIndex++
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Write Format Info (ECC L, Mask 0)
        writeFormatInfo(modules, n, FORMAT_INFO_L_MASK0)
        return modules
    }

    private fun buildDataCodewords(bytes: ByteArray, capacity: Int): IntArray {
        val bits = ArrayList<Int>(capacity * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }
        // Mode indicator: Byte = 0100
        pushBits(0b0100, 4)
        // Character count (8 bits for versions 1..9)
        pushBits(bytes.size, 8)
        for (b in bytes) {
            pushBits(b.toInt() and 0xFF, 8)
        }
        // Terminator (up to 4 zero bits)
        val remaining = capacity * 8 - bits.size
        repeat(minOf(4, remaining)) { bits.add(0) }
        // Pad to byte boundary
        while (bits.size % 8 != 0) bits.add(0)

        val result = IntArray(capacity)
        val filledBytes = bits.size / 8
        for (i in 0 until filledBytes) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[i * 8 + b]
            }
            result[i] = v
        }
        // Alternating pad codewords 0xEC, 0x11
        var padIndex = 0
        for (i in filledBytes until capacity) {
            result[i] = if (padIndex % 2 == 0) 0xEC else 0x11
            padIndex++
        }
        return result
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return gfExp[gfLog[a] + gfLog[b]]
    }

    private fun computeReedSolomon(data: IntArray, ecLen: Int): IntArray {
        // Generator polynomial (x - alpha^0)(x - alpha^1)...(x - alpha^(ecLen-1))
        var gen = IntArray(1) { 1 }
        for (i in 0 until ecLen) {
            val next = IntArray(gen.size + 1)
            val factor = gfExp[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], factor)
            }
            gen = next
        }
        val rem = IntArray(ecLen)
        for (d in data) {
            val factor = d xor rem[0]
            for (j in 0 until ecLen - 1) {
                rem[j] = rem[j + 1]
            }
            rem[ecLen - 1] = 0
            for (j in 0 until ecLen) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return rem
    }

    private fun placeFinderPattern(modules: Array<BooleanArray>, isFunction: Array<BooleanArray>, left: Int, top: Int) {
        val n = modules.size
        for (dy in -1..7) {
            val r = top + dy
            if (r !in 0 until n) continue
            for (dx in -1..7) {
                val c = left + dx
                if (c !in 0 until n) continue
                val inBox = dy in 0..6 && dx in 0..6
                val dark = inBox && (
                    dy == 0 || dy == 6 || dx == 0 || dx == 6 || (dy in 2..4 && dx in 2..4)
                    )
                modules[r][c] = dark
                isFunction[r][c] = true
            }
        }
    }

    private fun placeAlignmentPattern(modules: Array<BooleanArray>, isFunction: Array<BooleanArray>, cx: Int, cy: Int) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dark = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1
                modules[cy + dy][cx + dx] = dark
                isFunction[cy + dy][cx + dx] = true
            }
        }
    }

    private fun reserveFormatInfo(isFunction: Array<BooleanArray>, n: Int) {
        for (i in 0..8) {
            if (i != 6) {
                isFunction[8][i] = true
                isFunction[i][8] = true
            }
        }
        for (i in 0..7) {
            isFunction[8][n - 1 - i] = true
        }
        for (i in 0..6) {
            isFunction[n - 1 - i][8] = true
        }
    }

    private fun writeFormatInfo(modules: Array<BooleanArray>, n: Int, bits15: Int) {
        fun bit(posFromLsb: Int): Boolean = ((bits15 ushr posFromLsb) and 1) == 1
        // Primary copy around top-left finder
        val topLeftCoords = arrayOf(
            8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, 8 to 7, 8 to 8,
            7 to 8, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8
        )
        for (i in 0 until 15) {
            val (r, c) = topLeftCoords[i]
            modules[r][c] = bit(14 - i)
        }
        // Secondary copy split across bottom-left and top-right
        for (i in 0..6) {
            modules[n - 1 - i][8] = bit(14 - i)
        }
        for (i in 0..7) {
            modules[8][n - 8 + i] = bit(7 - i)
        }
    }
}

@Composable
fun PairingQrCodeCanvas(
    payload: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(payload) { PairingQrCodeEncoder.encode(payload) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(14.dp)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val count = matrix.size
            val quiet = 2
            val totalModules = count + quiet * 2
            val cellSize = minOf(size.width, size.height) / totalModules
            val offsetX = (size.width - cellSize * totalModules) / 2f
            val offsetY = (size.height - cellSize * totalModules) / 2f

            drawRect(color = Color.White, size = size)
            for (r in 0 until count) {
                for (c in 0 until count) {
                    if (matrix[r][c]) {
                        drawRect(
                            color = Color(0xFF0A1628),
                            topLeft = Offset(
                                x = offsetX + (c + quiet) * cellSize,
                                y = offsetY + (r + quiet) * cellSize
                            ),
                            size = Size(cellSize + 0.5f, cellSize + 0.5f)
                        )
                    }
                }
            }
        }
    }
}
