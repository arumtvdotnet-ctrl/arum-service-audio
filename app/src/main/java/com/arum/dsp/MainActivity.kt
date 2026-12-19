package com.arum.dsp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

private val CH_NAMES = listOf(
    "IN 1 (L)", "IN 2 (R)", "OUT 1 SUB", "OUT 2 LOW", "OUT 3 MID", "OUT 4 HIGH"
)
private val GRID_5X2 = listOf(
    "VOL", "MUTE", "SRC", "X-OVER", "PEQ 5B",
    "BASS+", "ECHO", "GATE", "LIMIT", "PRESET"
)
private val PEQ_DEFAULT_FREQ = listOf(63.0, 250.0, 1000.0, 4000.0, 12000.0)
private val PEQ_FREQ_MIN = listOf(20.0, 80.0, 250.0, 1000.0, 3500.0)
private val PEQ_FREQ_MAX = listOf(250.0, 1000.0, 4000.0, 10000.0, 20000.0)
private val PEQ_FREQ_STEP = listOf(5.0, 10.0, 50.0, 100.0, 250.0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ArumDspScreen()
            }
        }
    }
}

@Composable
private fun PeqCurveCanvas(
    gains: List<Double>,
    freqs: List<Double>,
    qValues: List<Double>,
    activeBand: Int,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(145.dp)
            .background(Color(0xFF02060C), RoundedCornerShape(10.dp))
    ) {
        val w = size.width
        val h = size.height
        val padL = 16f
        val padR = 12f
        val plotW = (w - padL - padR).coerceAtLeast(1f)
        val midY = h / 2f

        fun freqToX(f: Double): Float {
            val norm = (log10(f.coerceIn(20.0, 20000.0) / 20.0) / 3.0).toFloat()
            return padL + norm * plotW
        }

        fun dbToY(db: Double): Float {
            val clamped = db.coerceIn(-12.0, 12.0)
            return (midY - (clamped / 12.0) * (h * 0.42f)).toFloat()
        }

        listOf(20.0, 100.0, 500.0, 1000.0, 5000.0, 20000.0).forEach { f ->
            val x = freqToX(f)
            drawLine(Color(0xFF17253A), Offset(x, 8f), Offset(x, h - 8f), strokeWidth = 1.5f)
        }
        drawLine(Color(0xFF334155), Offset(padL, midY), Offset(w - padR, midY), strokeWidth = 2f)

        val path = Path()
        val steps = 140
        for (i in 0..steps) {
            val norm = i.toDouble() / steps
            val f = 20.0 * 1000.0.pow(norm)
            var totalDb = 0.0
            for (b in 0 until 5) {
                val g = gains.getOrElse(b) { 0.0 }
                val fc = freqs.getOrElse(b) { PEQ_DEFAULT_FREQ[b] }
                val q = qValues.getOrElse(b) { 1.2 }
                val oct = ln(f / fc) / ln(2.0)
                totalDb += g * exp(-0.5 * (oct * q * 1.4).pow(2.0))
            }
            val x = freqToX(f)
            val y = dbToY(totalDb)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = Color(0xFF00E676), style = Stroke(width = 3.5f))

        for (b in 0 until 5) {
            val cx = freqToX(freqs.getOrElse(b) { PEQ_DEFAULT_FREQ[b] })
            val cy = dbToY(gains.getOrElse(b) { 0.0 })
            val isActive = b == activeBand
            drawCircle(
                color = if (isActive) Color(0xFFFFE000) else Color(0xFF00B4FF),
                radius = if (isActive) 10f else 7f,
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
private fun ArumDspScreen() {
    val scope = rememberCoroutineScope()
    var activeCh by remember { mutableIntStateOf(2) }
    var selectedGrid by remember { mutableIntStateOf(4) }
    var activeBand by remember { mutableIntStateOf(0) }
    var peqParam by remember { mutableIntStateOf(0) }
    var peqFreqs by remember { mutableStateOf(PEQ_DEFAULT_FREQ.toMutableList()) }
    var peqQ by remember { mutableStateOf(mutableListOf(1.0, 1.2, 1.4, 1.2, 0.9)) }
    var state by remember { mutableStateOf(ChannelState()) }
    var status by remember { mutableStateOf("Menghubungkan ke 192.168.4.1...") }

    fun refresh(ch: Int = activeCh) {
        scope.launch {
            DspApi.getState(ch)
                .onSuccess {
                    state = it
                    status = if (it.muteAll) "MUTE ALL" else "ONLINE"
                }
                .onFailure { status = "Offline / Cek Wi-Fi AP" }
        }
    }

    LaunchedEffect(activeCh) { refresh(activeCh) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080E16))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("ARUM AUDIO v12.5 PRO", color = Color(0xFF00B4FF), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                Text(status, color = if (state.muteAll) Color(0xFFFF3D57) else Color(0xFF00E676), fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { refresh() }) { Text("Sync") }
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7A1C28)),
                    onClick = {
                        scope.launch {
                            DspApi.setParam(activeCh, "toggleAll=1")
                            refresh()
                        }
                    }
                ) { Text("MUTE ALL") }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.height(84.dp)
        ) {
            itemsIndexed(CH_NAMES) { idx, name ->
                val active = idx == activeCh
                Surface(
                    color = if (active) Color(0xFF0D3B66) else Color(0xFF121D2D),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(if (active) 2.dp else 1.dp, if (active) Color(0xFFFFE000) else Color(0xFF26466D)),
                    modifier = Modifier.clickable { activeCh = idx }
                ) {
                    Box(Modifier.padding(8.dp), contentAlignment = Alignment.Center) {
                        Text(name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.height(114.dp)
        ) {
            itemsIndexed(GRID_5X2) { idx, label ->
                val active = idx == selectedGrid
                Surface(
                    color = if (active) Color(0xFF0D3B66) else Color(0xFF121D2D),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(if (active) 2.dp else 1.dp, if (active) Color(0xFFFFE000) else Color(0xFF26466D)),
                    modifier = Modifier.clickable { selectedGrid = idx }
                ) {
                    Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            when (idx) {
                                0 -> "${state.vol}%"
                                1 -> if (state.mute) "MUTE" else "ON"
                                3 -> "${state.slope}dB"
                                4 -> "5-BAND"
                                else -> "EDIT"
                            },
                            color = Color.White,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        Surface(color = Color(0xFF121D2D), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Volume ${CH_NAMES[activeCh]}: ${state.vol}%", color = Color.White, fontSize = 13.sp)
                    OutlinedButton(onClick = {
                        scope.launch {
                            DspApi.setParam(activeCh, "toggleMute=1")
                            refresh()
                        }
                    }) { Text(if (state.mute) "UNMUTE CH" else "MUTE CH") }
                }
                Slider(
                    value = state.vol.toFloat(),
                    onValueChange = { state = state.copy(vol = it.toInt()) },
                    onValueChangeFinished = {
                        scope.launch { DspApi.setParam(activeCh, "vol=${state.vol}") }
                    },
                    valueRange = 0f..100f
                )
            }
        }

        if (selectedGrid == 4) {
            Surface(color = Color(0xFF121D2D), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("PEQ 5-Band", color = Color(0xFFFFE000), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("GAIN", "FREQ", "Q").forEachIndexed { idx, lbl ->
                                FilterChip(
                                    selected = peqParam == idx,
                                    onClick = { peqParam = idx },
                                    label = { Text(lbl, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    PeqCurveCanvas(
                        gains = state.peq,
                        freqs = peqFreqs,
                        qValues = peqQ,
                        activeBand = activeBand
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.peq.forEachIndexed { band, gain ->
                            val isSel = band == activeBand
                            Surface(
                                color = if (isSel) Color(0xFF0D3B66) else Color(0xFF0B1320),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (isSel) Color(0xFFFFE000) else Color(0xFF26466D)),
                                modifier = Modifier.weight(1f).clickable { activeBand = band }
                            ) {
                                Column(
                                    Modifier.padding(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("B${band + 1}", color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        when (peqParam) {
                                            0 -> String.format("%+.1f", gain)
                                            1 -> "${peqFreqs[band].toInt()}Hz"
                                            else -> String.format("Q%.1f", peqQ[band])
                                        },
                                        color = Color.White,
                                        fontSize = 10.sp
                                    )
                                    Button(
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.fillMaxWidth().height(30.dp),
                                        onClick = {
                                            activeBand = band
                                            when (peqParam) {
                                                0 -> {
                                                    val next = (gain + 0.5).coerceIn(-12.0, 12.0)
                                                    scope.launch {
                                                        DspApi.setPeqBand(activeCh, band, next)
                                                        refresh()
                                                    }
                                                }
                                                1 -> {
                                                    val nextFreq = (peqFreqs[band] + PEQ_FREQ_STEP[band])
                                                        .coerceIn(PEQ_FREQ_MIN[band], PEQ_FREQ_MAX[band])
                                                    peqFreqs = peqFreqs.toMutableList().also { it[band] = nextFreq }
                                                }
                                                else -> {
                                                    val nextQ = (peqQ[band] + 0.1).coerceIn(0.4, 4.0)
                                                    peqQ = peqQ.toMutableList().also { it[band] = nextQ }
                                                }
                                            }
                                        }
                                    ) { Text("+") }
                                    OutlinedButton(
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.fillMaxWidth().height(30.dp),
                                        onClick = {
                                            activeBand = band
                                            when (peqParam) {
                                                0 -> {
                                                    val next = (gain - 0.5).coerceIn(-12.0, 12.0)
                                                    scope.launch {
                                                        DspApi.setPeqBand(activeCh, band, next)
                                                        refresh()
                                                    }
                                                }
                                                1 -> {
                                                    val nextFreq = (peqFreqs[band] - PEQ_FREQ_STEP[band])
                                                        .coerceIn(PEQ_FREQ_MIN[band], PEQ_FREQ_MAX[band])
                                                    peqFreqs = peqFreqs.toMutableList().also { it[band] = nextFreq }
                                                }
                                                else -> {
                                                    val nextQ = (peqQ[band] - 0.1).coerceIn(0.4, 4.0)
                                                    peqQ = peqQ.toMutableList().also { it[band] = nextQ }
                                                }
                                            }
                                        }
                                    ) { Text("-") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
