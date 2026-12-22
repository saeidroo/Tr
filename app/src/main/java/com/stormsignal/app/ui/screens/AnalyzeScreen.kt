package com.stormsignal.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.R
import com.stormsignal.app.data.ai.DeepAuditUiState
import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.stormsignal.app.domain.model.EngineHealthStatus
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.ui.StormUiState
import com.stormsignal.app.ui.components.CarbonMasterForecastCard
import com.stormsignal.app.ui.components.DirectionPill
import com.stormsignal.app.ui.components.MetricBadge
import com.stormsignal.app.ui.components.NeonColorPill
import com.stormsignal.app.ui.components.NeonTableContainer
import com.stormsignal.app.ui.components.NeonTableHeader
import com.stormsignal.app.ui.components.NeonTableRow
import com.stormsignal.app.ui.components.PriceActionIchimokuCard
import com.stormsignal.app.ui.components.ScoreProgressBar
import com.stormsignal.app.ui.components.SectionHeader
import com.stormsignal.app.ui.components.StormCandlestickChart
import com.stormsignal.app.ui.components.StormCard
import com.stormsignal.app.ui.components.directionColor
import com.stormsignal.app.ui.components.verdictColor
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.AccentIndigo
import com.stormsignal.app.ui.theme.BearCrimson
import com.stormsignal.app.ui.theme.BearCrimsonGlow
import com.stormsignal.app.ui.theme.BearCrimsonSoft
import com.stormsignal.app.ui.theme.BullEmerald
import com.stormsignal.app.ui.theme.BullEmeraldGlow
import com.stormsignal.app.ui.theme.MonoLargeStyle
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.NeonCyan
import com.stormsignal.app.ui.theme.NeonEmerald
import com.stormsignal.app.ui.theme.NeonGold
import com.stormsignal.app.ui.theme.NeonMagenta
import com.stormsignal.app.ui.theme.NeonPurple
import com.stormsignal.app.ui.theme.StormBorder
import com.stormsignal.app.ui.theme.StormSurfaceElevated
import com.stormsignal.app.ui.theme.StormTextMuted
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.StormTheme
import com.stormsignal.app.ui.theme.WarnAmber
import com.stormsignal.app.ui.theme.WarnAmberGlow
import com.stormsignal.app.ui.theme.WarnAmberSoft
import com.stormsignal.app.ui.theme.withNeonGlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AnalyzeScreen(
    state: StormUiState,
    isProMode: Boolean = false,
    onAnalyze: (symbol: String, interval: String, source: String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRunDeepAudit: () -> Unit,
    onOpenGenesis: () -> Unit,
    onTrackSignal: () -> Unit,
    onCancelDeepAudit: () -> Unit = {}
) {
    DisposableEffect(Unit) {
        onDispose { onCancelDeepAudit() }
    }
    var symbolInput by remember(state.selectedSymbol) { mutableStateOf(state.selectedSymbol) }
    var showSuggestions by remember { mutableStateOf(false) }
    var showAllEngines by remember { mutableStateOf(false) }
    var showDetails by remember(isProMode) { mutableStateOf(isProMode) }
    val cTheme = StormTheme.colors

    val quickSymbols = remember {
        listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "PAXGUSDT", "XAGUSD", "ICPUSDT", "XRPUSDT", "BNBUSDT")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Symbol, Timeframe & Exchange Control Bar
        item {
            StormCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = symbolInput,
                            onValueChange = { typed ->
                                symbolInput = typed
                                showSuggestions = true
                                onSearchQueryChange(typed)
                            },
                            placeholder = { Text("چند حرف اول نام یا نماد را بنویسید (مثلاً PE، Chain، سول)", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = AccentCyan) },
                            trailingIcon = {
                                if (symbolInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            symbolInput = ""
                                            showSuggestions = true
                                            onSearchQueryChange("")
                                        },
                                        modifier = Modifier.testTag("clear_symbol_input")
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "پاک کردن و جستجوی ارز", tint = StormTextSecondary)
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    showSuggestions = false
                                    onAnalyze(symbolInput, state.selectedInterval, state.selectedSource)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("symbol_search_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = StormBorder,
                                focusedTextColor = StormTextPrimary,
                                unfocusedTextColor = StormTextPrimary
                            )
                        )
                        Button(
                            onClick = {
                                showSuggestions = false
                                onAnalyze(symbolInput, state.selectedInterval, state.selectedSource)
                            },
                            enabled = !state.isAnalyzing,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("run_analyze_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color(0xFF070B14))
                        ) {
                            if (state.isAnalyzing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF070B14))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_analyze))
                            }
                        }
                    }

                    Text(
                        text = if (state.marketCatalogSize > 0) {
                            "جستجوی زنده در ${state.marketCatalogSize}+ ارز ۶ صرافی (Binance, OKX, KuCoin, Gate, MEXC, Kraken) و CoinGecko"
                        } else {
                            "با نوشتن چند حرف اول نام انگلیسی، نماد یا نام فارسی، ارز از ۶ صرافی و CoinGecko پیشنهاد می‌شود"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StormTextMuted
                    )

                    // Live Market Autocomplete Suggestions Box
                    AnimatedVisibility(visible = showSuggestions) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = StormSurfaceElevated,
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (symbolInput.isBlank()) "پیشنهادهای کل بازار" else "نتایج جستجو در صرافی‌ها و مارکت",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AccentCyan
                                    )
                                    Text(
                                        text = "بستن",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StormTextSecondary,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { showSuggestions = false }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("close_search_suggestions")
                                    )
                                }

                                if (state.isSearchingCoins) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(2.dp),
                                        color = AccentCyan,
                                        trackColor = StormBorder
                                    )
                                }

                                val suggestions = state.searchResults.take(10)
                                if (suggestions.isEmpty() && !state.isSearchingCoins) {
                                    Text(
                                        text = "موردی در کاتالوگ پیدا نشد؛ می‌توانید دکمه تحلیل مستقیم را بزنید.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StormTextSecondary,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                } else {
                                    suggestions.forEachIndexed { idx, item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .clickable {
                                                    symbolInput = item.symbol
                                                    showSuggestions = false
                                                    onAnalyze(item.symbol, state.selectedInterval, state.selectedSource)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                                .testTag("search_suggestion_${item.symbol}"),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = item.symbol,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = StormTextPrimary,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    if (item.marketCapRank != null) {
                                                        Text(
                                                            text = "#${item.marketCapRank}",
                                                            style = MonoNumberStyle.copy(fontSize = 10.sp),
                                                            color = AccentCyan
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = buildString {
                                                        append(item.displayName)
                                                        if (item.sources.isNotEmpty()) {
                                                            append(" · ")
                                                            append(item.sources.take(3).joinToString("/"))
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StormTextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                if (item.price != null && item.price > 0.0) {
                                                    Text(
                                                        text = "$${TechnicalBrainEngine.formatSmartPrice(item.price)}",
                                                        style = MonoNumberStyle.copy(fontSize = 12.sp),
                                                        color = StormTextPrimary
                                                    )
                                                    val chg = item.change24hPct ?: 0.0
                                                    Text(
                                                        text = "${"%+.2f".format(chg)}%",
                                                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                                                        color = if (chg >= 0.0) BullEmeraldGlow else BearCrimsonGlow
                                                    )
                                                } else {
                                                    Text(
                                                        text = "تحلیل زنده ←",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = AccentCyan
                                                    )
                                                }
                                            }
                                        }
                                        if (idx < suggestions.lastIndex) {
                                            HorizontalDivider(color = StormBorder.copy(alpha = 0.5f))
                                        }
                                    }
                                }

                                val typedCanonical = MarketDataRepository.normalizeSymbol(symbolInput)
                                if (symbolInput.trim().length >= 2 && suggestions.none { it.symbol.equals(typedCanonical, ignoreCase = true) }) {
                                    HorizontalDivider(color = StormBorder)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                symbolInput = typedCanonical
                                                showSuggestions = false
                                                onAnalyze(typedCanonical, state.selectedInterval, state.selectedSource)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 12.dp)
                                            .testTag("search_direct_analyze"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "تحلیل مستقیم «$typedCanonical» از ۶ صرافی",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AccentCyan
                                        )
                                        Icon(Icons.Rounded.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Quick Symbol Chips + All-Market Browser Chip
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = showSuggestions,
                                onClick = {
                                    showSuggestions = !showSuggestions
                                    if (showSuggestions) onSearchQueryChange(if (symbolInput == state.selectedSymbol) "" else symbolInput)
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = {
                                    Text(
                                        text = if (state.marketCatalogSize > 0) "کل بازار (${state.marketCatalogSize}+)" else "کل بازار",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag("browse_market_coins_chip"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyanSoft,
                                    selectedLabelColor = AccentCyan
                                )
                            )
                        }
                        items(quickSymbols) { sym ->
                            val label = when (sym) {
                                "PAXGUSDT" -> "طلا (PAXG)"
                                "XAGUSD" -> "نقره (XAG)"
                                else -> sym.removeSuffix("USDT")
                            }
                            FilterChip(
                                selected = state.selectedSymbol == sym,
                                onClick = {
                                    symbolInput = sym
                                    showSuggestions = false
                                    onAnalyze(sym, state.selectedInterval, state.selectedSource)
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.testTag("quick_sym_$sym"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyanSoft,
                                    selectedLabelColor = AccentCyan
                                )
                            )
                        }
                    }

                    // Timeframes + Exchange Source Row (scrollable for all 5 timeframes: 15m..1w)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(MarketDataRepository.SUPPORTED_INTERVALS) { tf ->
                            FilterChip(
                                selected = state.selectedInterval == tf,
                                onClick = { onAnalyze(state.selectedSymbol, tf, state.selectedSource) },
                                label = {
                                    Text(
                                        text = if (tf == "1w") "1w (هفتگی)" else tf,
                                        style = MonoNumberStyle.copy(fontSize = 11.sp)
                                    )
                                },
                                modifier = Modifier.testTag("tf_chip_$tf"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyanSoft,
                                    selectedLabelColor = AccentCyan
                                )
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MarketDataRepository.SUPPORTED_SOURCES) { src ->
                            FilterChip(
                                selected = state.selectedSource == src,
                                onClick = { onAnalyze(state.selectedSymbol, state.selectedInterval, src) },
                                label = { Text(src, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("src_chip_$src")
                            )
                        }
                    }
                }
            }
        }

        // Error banner if failed
        state.analysisError?.let { err ->
            item {
                StormCard(borderColor = BearCrimson, containerColor = BearCrimsonSoft.copy(alpha = 0.35f)) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = BearCrimsonGlow)
                        Text(err, style = MaterialTheme.typography.bodySmall, color = StormTextPrimary)
                    }
                }
            }
        }

        val analysis = state.analysis
        if (analysis == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = AccentCyan)
                        Text("در حال تحلیل سه‌مغز و تایید تایم‌فریم‌های چندگانه...", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                    }
                }
            }
            return@LazyColumn
        }

        // Persistent restrained risk reminder
        item {
            com.stormsignal.app.ui.components.RiskWarningBanner()
        }

        // Interactive Candlestick Chart + Price Action + Ichimoku Kumo + SMC + SL/TP + Future Path
        item {
            StormCandlestickChart(analysis = analysis)
        }

        // Carbon-Grade Master Market Forecast Card (Bull/Range/Bear %, k-NN Analogs, Magnets, 3 Scenarios)
        analysis.forecast?.let { fc ->
            item {
                CarbonMasterForecastCard(forecast = fc)
            }
        }

        // Unified 3-Brain Consensus Hero Card
        item {
            val c = analysis.consensus
            val vCol = verdictColor(c.verdict)
            SectionHeader(
                title = stringResource(R.string.section_consensus),
                subtitle = "وزن‌دهی متعادل: ۳۵٪ تکنیکال · ۳۵٪ جنسیس ۶۴ · ۳۰٪ تاریخی"
            )
            Spacer(Modifier.height(4.dp))
            StormCard(borderColor = vCol.copy(alpha = 0.6f)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                c.verdict.labelFa,
                                style = MaterialTheme.typography.titleLarge.withNeonGlow(vCol, blurRadius = 18f, alpha = 0.65f),
                                color = vCol
                            )
                            Text(
                                text = "$${TechnicalBrainEngine.formatSmartPrice(analysis.price)}  (${"%+.2f".format(analysis.change24hPct)}%)",
                                style = MonoLargeStyle.copy(fontSize = 18.sp).withNeonGlow(NeonCyan, blurRadius = 11f, alpha = 0.42f),
                                color = StormTextPrimary
                            )
                        }
                        DirectionPill(c.direction, "رتبه ${c.signalGrade}")
                    }

                    if (c.marketRegimeFa.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AccentCyanSoft,
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "رژیم فعلی بازار: ${c.marketRegimeFa}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    val contract = analysis.contract
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NeonColorPill(
                            text = if (contract.droppedFormingBar) "${contract.closedBarsCount} کندل بسته (بدون کندل ناقص)" else "${contract.closedBarsCount} کندل بسته",
                            color = if (contract.insufficientData) BearCrimsonGlow else BullEmeraldGlow
                        )
                        NeonColorPill(
                            text = c.calibrationStatusFa,
                            color = if (c.isProbabilityCalibrated) NeonCyan else WarnAmberGlow
                        )
                    }
                    if (contract.staleDataWarning || (contract.crossExchangeSpreadPct ?: 0.0) > 1.5 || contract.insufficientData || !contract.dailyBoundaryOk || contract.isProxyInstrument) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = WarnAmberSoft.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.55f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (contract.isProxyInstrument) {
                                    Text(
                                        "• دارایی جایگزین (Proxy): ${contract.proxyAssetLabel.ifBlank { analysis.canonicalSymbol }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = WarnAmberGlow
                                    )
                                }
                                if (contract.insufficientData) {
                                    Text("• داده معتبر برای تحلیل کامل کافی نیست (حداقل ۳۰ کندل بسته لازم است).", style = MaterialTheme.typography.bodySmall, color = BearCrimsonGlow)
                                }
                                if (contract.staleDataWarning) {
                                    Text("• هشدار تأخیر/قدیمی بودن کندل یا قیمت دریافتی از صرافی.", style = MaterialTheme.typography.bodySmall, color = WarnAmberGlow)
                                }
                                val spreadPct = contract.crossExchangeSpreadPct
                                if (spreadPct != null && spreadPct > 1.5) {
                                    Text("• اختلاف قیمت بین صرافی‌ها: ${"%.2f".format(spreadPct)}%", style = MaterialTheme.typography.bodySmall, color = WarnAmberGlow)
                                }
                                if (!contract.dailyBoundaryOk) {
                                    Text("• مرز UTC یا گپ کندل‌های روزانه دارای عدم تطابق است.", style = MaterialTheme.typography.bodySmall, color = WarnAmberGlow)
                                }
                            }
                        }
                    }

                    Text(c.summaryFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricBadge("امتیاز اجماع", "${"%.1f".format(c.unifiedScore0To100)}/100", vCol, Modifier.weight(1f))
                        MetricBadge("اطمینان", "${"%.0f".format(c.confidence0To100)}%", AccentCyan, Modifier.weight(1f))
                        MetricBadge("سلامت داده", "${(analysis.contract.integrityScore * 100).toInt()}%", BullEmerald, Modifier.weight(1f))
                    }

                    HorizontalDivider(color = StormBorder)

                    // Always-accessible 1-tap WAIT / rejection reason & last data timestamp + disclaimer
                    val lastBarTimeText = remember(analysis.analyzedAtMs) {
                        if (analysis.analyzedAtMs <= 0L) "نامشخص"
                        else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(analysis.analyzedAtMs))
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "آخرین زمان داده: $lastBarTimeText · منبع: ${analysis.source}",
                                style = MonoNumberStyle.copy(fontSize = 11.sp),
                                color = cTheme.textMuted
                            )
                            Text(
                                text = if (c.vetoReasonsFa.isNotEmpty()) {
                                    "دلیل احتیاط / WAIT: ${c.vetoReasonsFa.first()}"
                                } else {
                                    "کد رد فعالی ثبت نشده است."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (c.vetoReasonsFa.isNotEmpty()) cTheme.warnOnSoft else cTheme.bullOnSoft
                            )
                            Text(
                                text = stringResource(R.string.alert_disclaimer),
                                style = MaterialTheme.typography.labelSmall,
                                color = cTheme.infoOnSoft
                            )
                        }
                    }

                    // Compact transparency strip (visible in both Simple & Pro modes)
                    val techHealthyCount = analysis.technical.activeEngineCount
                    val techDisabledCount = analysis.technical.disabledEngineCount
                    val techHealthSummaryText = if (analysis.technical.insufficientData) {
                        "تکنیکال: INSUFFICIENT_DATA"
                    } else {
                        "تکنیکال: $techHealthyCount فعال / $techDisabledCount غیرفعال"
                    }
                    val techHealthSummaryCol = if (analysis.technical.insufficientData) cTheme.bearOnSoft else if (techDisabledCount > 0) cTheme.warnOnSoft else cTheme.bullOnSoft
                    val techHealthSummaryBg = if (analysis.technical.insufficientData) cTheme.bearSoft else if (techDisabledCount > 0) cTheme.warnSoft else cTheme.bullSoft
                    val partCount = c.participatingBrains.size
                    val unavailCount = c.unavailableBrains.size
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("analyze_transparency_summary_strip"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cTheme.infoSoft,
                            border = BorderStroke(1.dp, cTheme.info.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("consensus_participation_chip")
                        ) {
                            Text(
                                text = if (unavailCount > 0) "مغزهای فعال: $partCount · ناموجود: $unavailCount" else "مغزهای فعال: $partCount/3",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = cTheme.infoOnSoft,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = techHealthSummaryBg,
                            border = BorderStroke(1.dp, techHealthSummaryCol.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("tech_health_summary_chip")
                        ) {
                            Text(
                                text = techHealthSummaryText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = techHealthSummaryCol,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Progressive Disclosure toggle for brain shares, raw bars & Genesis link
                    if (!isProMode) {
                        OutlinedButton(
                            onClick = { showDetails = !showDetails },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("analyze_toggle_details_button"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Icon(
                                if (showDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (showDetails) "جمع‌کردن جزئیات تحلیلی" else stringResource(R.string.action_details)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showDetails || isProMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Active Brains Progress Bars with exact normalized weights
                            val wTechPct = (c.technicalWeight * 100).toInt()
                            val wGenPct = (c.genesisWeight * 100).toInt()
                            val wHistPct = (c.historicalWeight * 100).toInt()
                            val histActive = analysis.historical.isParticipatingInConsensus
                            ScoreProgressBar(
                                label = "مغز ۱: تکنیکال ۱۶ موتوره ($wTechPct% · ${analysis.technical.direction.labelFa})",
                                score0To100 = analysis.technical.score0To100,
                                color = directionColor(analysis.technical.direction),
                                trailingText = "${"%.1f".format(analysis.technical.score0To10)}/10"
                            )
                            ScoreProgressBar(
                                label = "مغز ۲: جنسیس ۶۴ درس جهت‌دار ($wGenPct% · ${analysis.genesis.direction.labelFa})",
                                score0To100 = analysis.genesis.directionalScore0To100,
                                color = directionColor(analysis.genesis.direction),
                                trailingText = "${"%.1f".format(analysis.genesis.directionalScore0To10)}/10 | کیفیت ${"%.1f".format(analysis.genesis.qualityGateScore0To10)}"
                            )
                            ScoreProgressBar(
                                label = if (histActive) {
                                    "مغز ۳: حافظه تاریخی ($wHistPct% · ${analysis.historical.direction.labelFa})"
                                } else {
                                    "مغز ۳: حافظه تاریخی (۰٪ · ${analysis.historical.validationStatus})"
                                },
                                score0To100 = if (histActive) analysis.historical.score0To100 else 50.0,
                                color = if (histActive) directionColor(analysis.historical.direction) else StormTextMuted,
                                trailingText = if (histActive && analysis.historical.longProb.isFinite() && analysis.historical.shortProb.isFinite()) {
                                    "L ${(analysis.historical.longProb * 100).toInt()}% / S ${(analysis.historical.shortProb * 100).toInt()}%"
                                } else {
                                    "بدون رأی (—)"
                                }
                            )
                            if (!histActive) {
                                Text(
                                    text = c.calibrationStatusFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarnAmberGlow
                                )
                            }

                            if (c.brainDirections.isNotEmpty() || c.brainStatuses.isNotEmpty() || c.unavailableBrains.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("consensus_brains_detail_panel")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "وضعیت مشارکت مغزها در اجماع:",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        @OptIn(ExperimentalLayoutApi::class)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val allBrains = listOf("TECHNICAL", "GENESIS", "HISTORICAL")
                                            allBrains.forEach { brain ->
                                                val active = brain in c.participatingBrains
                                                val bDir = c.brainDirections[brain]
                                                val bStatus = c.brainStatuses[brain] ?: if (active) "ACTIVE" else "UNAVAILABLE"
                                                val bg = if (active) cTheme.bullSoft else cTheme.warnSoft
                                                val fg = if (active) cTheme.bullOnSoft else cTheme.warnOnSoft
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = bg,
                                                    border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
                                                ) {
                                                    val dirLabel = bDir?.let { " (${it.labelFa})" } ?: ""
                                                    Text(
                                                        text = "$brain: $bStatus$dirLabel",
                                                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                                                        color = fg,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (c.vetoReasonsFa.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = WarnAmberSoft.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.5f))
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("فیلترها و هشدارهای محافظت سرمایه:", style = MaterialTheme.typography.labelMedium, color = WarnAmberGlow)
                                        c.vetoReasonsFa.forEach { reason ->
                                            Text("• $reason", style = MaterialTheme.typography.bodySmall, color = StormTextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "مشاهده جزئیات ۶۴ درس جنسیس ←",
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentCyan,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onOpenGenesis() }
                            .padding(vertical = 8.dp)
                            .testTag("analyze_open_genesis_link")
                    )
                }
            }
        }

        // Real Multi-Timeframe Alignment Matrix (15m / 1h / 4h / 1d / 1w)
        item {
            SectionHeader(
                title = stringResource(R.string.section_mtf),
                subtitle = "دریافت مستقیم کندل واقعی هر ۵ تایم‌فریم (15m تا 1w) و ارزیابی هم‌راستایی روند",
                accentColor = NeonCyan
            )
            Spacer(Modifier.height(4.dp))
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val rows = if (maxWidth < 480.dp) {
                    analysis.mtfAlignments.chunked(3)
                } else {
                    listOf(analysis.mtfAlignments)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { tf ->
                                MtfAlignmentTile(tf = tf, modifier = Modifier.weight(1f))
                            }
                            if (rowItems.size < 3 && rows.size > 1) {
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Structural Trade Plan (Colorful Neon Levels Table — NO AutoPilot!)
        item {
            val plan = analysis.tradePlan
            val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
            SectionHeader(
                title = stringResource(R.string.section_trade_plan),
                subtitle = "جدول رنگی سطوح ورود، حد ضرر و اهداف سه‌گانه + ارزش انتظاری خالص پس از کارمزد",
                accentColor = NeonEmerald
            )
            Spacer(Modifier.height(4.dp))
            StormCard(borderColor = if (plan.side == SignalDirection.NEUTRAL) WarnAmber.copy(alpha = 0.5f) else NeonEmerald.copy(alpha = 0.5f)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (plan.side == SignalDirection.NEUTRAL) {
                        Text(plan.invalidationFa, style = MaterialTheme.typography.bodyMedium, color = WarnAmberGlow)
                    } else {
                        val tp1Pct = kotlin.math.abs((plan.tp1 - plan.entry) / plan.entry.coerceAtLeast(1e-9)) * 100.0
                        val tp2Pct = kotlin.math.abs((plan.tp2 - plan.entry) / plan.entry.coerceAtLeast(1e-9)) * 100.0
                        val tp3Pct = kotlin.math.abs((plan.tp3 - plan.entry) / plan.entry.coerceAtLeast(1e-9)) * 100.0

                        data class PlanRow(val label: String, val price: String, val badge: String, val color: Color)
                        val rows = listOf(
                            PlanRow("نقطه ورود (${plan.side.labelFa})", pFmt(plan.entry), "ورود پایه", NeonCyan),
                            PlanRow("حد ضرر (SL)", pFmt(plan.sl), "-${"%.2f".format(plan.slDistPct)}%", NeonMagenta),
                            PlanRow("هدف اول (TP1)", pFmt(plan.tp1), "+${"%.1f".format(tp1Pct)}% · R:${"%.1f".format(plan.rr1)}", NeonEmerald),
                            PlanRow("هدف دوم (TP2)", pFmt(plan.tp2), "+${"%.1f".format(tp2Pct)}% · R:${"%.1f".format(plan.rr2)}", BullEmeraldGlow),
                            PlanRow("هدف سوم (TP3)", pFmt(plan.tp3), "+${"%.1f".format(tp3Pct)}% · R:${"%.1f".format(plan.rr3)}", NeonGold)
                        )

                        NeonTableContainer(accentColor = NeonEmerald) {
                            NeonTableHeader(
                                columns = listOf("سطح معاملاتی" to 1.4f, "قیمت دقیق" to 1.1f, "فاصله / R:R" to 1.2f),
                                accentColor = NeonEmerald
                            )
                            rows.forEachIndexed { idx, r ->
                                NeonTableRow(index = idx, accentColor = r.color) {
                                    Text(
                                        text = r.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = r.color,
                                        modifier = Modifier.weight(1.4f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = r.price,
                                        style = MonoNumberStyle.copy(fontSize = 12.sp).withNeonGlow(r.color, 6f, 0.35f),
                                        color = StormTextPrimary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.weight(1.1f),
                                        maxLines = 1
                                    )
                                    Box(modifier = Modifier.weight(1.2f), contentAlignment = Alignment.CenterEnd) {
                                        NeonColorPill(text = r.badge, color = r.color)
                                    }
                                }
                                if (idx < rows.lastIndex) HorizontalDivider(color = StormBorder.copy(alpha = 0.32f))
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBadge(
                                if (plan.isProbabilityCalibrated) "شانس برد (کالیبره)" else "تخمین برد (غیرکالیبره)",
                                "${(plan.winProbEst * 100).toInt()}%",
                                if (plan.isProbabilityCalibrated) NeonCyan else WarnAmberGlow,
                                Modifier.weight(1f)
                            )
                            MetricBadge(
                                if (plan.evIsHeuristic) "EV تخمینی*" else "EV خالص",
                                "${"%+.2f".format(plan.evNetPct)}%",
                                if (plan.evNetPct > 0) NeonEmerald else BearCrimsonGlow,
                                Modifier.weight(1f)
                            )
                            MetricBadge("ATR%", "${"%.2f".format(plan.atrPct)}%", NeonGold, Modifier.weight(1f))
                        }
                        Text(plan.invalidationFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                        OutlinedButton(
                            onClick = onTrackSignal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("track_signal_button"),
                            border = BorderStroke(1.2.dp, NeonCyan.copy(alpha = 0.70f))
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ثبت در پیگیری زنده ارزهای معرفی‌شده", color = NeonCyan, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Local Deterministic Technical Audit Card
        item {
            SectionHeader(
                title = stringResource(R.string.section_gemini_audit),
                subtitle = "گزارش تحلیلی محلی بر مبنای اجماع، وتوها و کیفیت داده"
            )
            Spacer(Modifier.height(4.dp))
            StormCard(borderColor = AccentIndigo.copy(alpha = 0.55f)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AccentIndigo)
                            Text("ممیزی محلی قطعی", style = MaterialTheme.typography.titleSmall, color = StormTextPrimary)
                        }
                        Button(
                            onClick = onRunDeepAudit,
                            enabled = state.deepAuditState !is DeepAuditUiState.Loading,
                            modifier = Modifier.testTag("gemini_deep_audit_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo, contentColor = Color(0xFF070B14))
                        ) {
                            Text(
                                text = when (state.deepAuditState) {
                                    is DeepAuditUiState.Loading -> "در حال محاسبه..."
                                    is DeepAuditUiState.Streaming -> "در حال آماده‌سازی..."
                                    else -> stringResource(R.string.action_deep_audit)
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    when (val audit = state.deepAuditState) {
                        is DeepAuditUiState.Idle -> {
                            Text(
                                text = "برای تولید گزارش قطعی و آفلاین از وضعیت اجماع، کیفیت داده هر مغز، وضعیت EMA200/BTC و وتوهای فعال، دکمه ممیزی محلی را لمس کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StormTextSecondary
                            )
                        }
                        is DeepAuditUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentIndigo)
                                Text("در حال ساخت گزارش ممیزی محلی قطعی...", style = MaterialTheme.typography.bodySmall, color = AccentIndigo)
                            }
                        }
                        is DeepAuditUiState.Streaming -> {
                            Text(audit.modelUsed, style = MaterialTheme.typography.labelSmall, color = AccentCyan)
                            Text(audit.text, style = MaterialTheme.typography.bodyMedium, color = StormTextPrimary)
                        }
                        is DeepAuditUiState.Success -> {
                            Text(audit.modelUsed, style = MaterialTheme.typography.labelSmall, color = BullEmeraldGlow)
                            Text(audit.text, style = MaterialTheme.typography.bodyMedium, color = StormTextPrimary)
                        }
                        is DeepAuditUiState.Error -> {
                            Text(audit.message, style = MaterialTheme.typography.bodySmall, color = BearCrimsonGlow)
                        }
                    }
                }
            }
        }

        // Institutional Pure Price Action, Tech Report, Backtest & 16-Engine Breakdown (Details / Pro Mode)
        if (showDetails || isProMode) {
            item {
                PriceActionIchimokuCard(tech = analysis.technical)
            }

            state.technicalReport?.let { rep ->
                item {
                    com.stormsignal.app.ui.components.TechnicalIntelligenceReportCard(report = rep)
                }
                rep.mtfDecision?.let { mtf ->
                    item {
                        com.stormsignal.app.ui.components.MultiTimeframeMatrixCard(decision = mtf)
                    }
                }
            }

            state.fullBacktestReport?.let { bt ->
                item {
                    com.stormsignal.app.ui.components.BacktestValidationCard(report = bt, isProMode = isProMode)
                }
            }

            // 16-Engine Professor TechnicalBrain Breakdown
            item {
                SectionHeader(
                    title = stringResource(R.string.section_tech_engines),
                    subtitle = "وزن‌دهی پویا بر اساس رژیم ADX · خرید: ${analysis.technical.bullCount} · فروش: ${analysis.technical.bearCount} · خنثی: ${analysis.technical.neutralCount}",
                    trailing = {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { showAllEngines = !showAllEngines }
                                .padding(6.dp)
                                .testTag("toggle_all_16_engines"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (showAllEngines) "جمع‌کردن" else "نمایش همه ۱۶ موتور", style = MaterialTheme.typography.labelMedium, color = AccentCyan)
                            Icon(
                                if (showAllEngines) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = AccentCyan
                            )
                        }
                    }
                )
                Spacer(Modifier.height(4.dp))
                if (analysis.technical.pillarScores.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        analysis.technical.pillarScores.forEach { (pillar, score) ->
                            val validScore = score.isFinite()
                            val pCol = when {
                                !validScore -> StormTextSecondary
                                score >= 5.6 -> BullEmeraldGlow
                                score <= 4.4 -> BearCrimsonGlow
                                else -> WarnAmberGlow
                            }
                            MetricBadge(pillar, if (validScore) "${"%.1f".format(score)}" else "—", pCol, Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                if (analysis.technical.engineHealthStatuses.isNotEmpty()) {
                    val grouped = analysis.technical.engineHealthStatuses.values.groupingBy { it }.eachCount()
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .testTag("tech_engine_health_breakdown"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EngineHealthStatus.entries.forEach { st ->
                            val cnt = grouped[st] ?: 0
                            if (cnt > 0) {
                                val (bg, fg) = when (st) {
                                    EngineHealthStatus.ACTIVE_VALID -> cTheme.bullSoft to cTheme.bullOnSoft
                                    EngineHealthStatus.ACTIVE_PARTIAL -> cTheme.warnSoft to cTheme.warnOnSoft
                                    EngineHealthStatus.DISABLED -> cTheme.neutralSoft to cTheme.textMuted
                                    EngineHealthStatus.INVALID_DATA,
                                    EngineHealthStatus.COMPUTATION_ERROR -> cTheme.bearSoft to cTheme.bearOnSoft
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = bg,
                                    border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = "${st.name}: $cnt",
                                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                                        color = fg,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                val displayed = if (showAllEngines) analysis.technical.engines else analysis.technical.engines.take(6)
                NeonTableContainer(accentColor = NeonCyan) {
                    NeonTableHeader(
                        columns = listOf("موتور تحلیل و جزئیات" to 2.5f, "دسته" to 0.85f, "نمره" to 0.75f),
                        accentColor = NeonCyan
                    )
                    displayed.forEachIndexed { idx, eng ->
                        val engValid = eng.score0To10.isFinite()
                        val engHealth = analysis.technical.engineHealthStatuses[eng.id]
                        val col = when {
                            !engValid -> StormTextSecondary
                            eng.score0To10 >= 5.6 -> NeonEmerald
                            eng.score0To10 <= 4.4 -> BearCrimsonGlow
                            else -> NeonGold
                        }
                        val catCol = when {
                            eng.category.contains("روند") || eng.category.contains("ایچیموکو") -> NeonCyan
                            eng.category.contains("ساختار") || eng.category.contains("پرایس") -> NeonPurple
                            eng.category.contains("SMC") || eng.category.contains("نقدینگی") -> NeonMagenta
                            eng.category.contains("مومنتوم") -> NeonGold
                            else -> NeonEmerald
                        }
                        NeonTableRow(index = idx, accentColor = catCol) {
                            Column(modifier = Modifier.weight(2.5f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        eng.nameFa,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StormTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    engHealth?.let { st ->
                                        val hCol = when (st) {
                                            EngineHealthStatus.ACTIVE_VALID -> cTheme.bullOnSoft
                                            EngineHealthStatus.ACTIVE_PARTIAL -> cTheme.warnOnSoft
                                            EngineHealthStatus.DISABLED -> cTheme.textMuted
                                            EngineHealthStatus.INVALID_DATA,
                                            EngineHealthStatus.COMPUTATION_ERROR -> cTheme.bearOnSoft
                                        }
                                        Text(
                                            text = st.name,
                                            style = MonoNumberStyle.copy(fontSize = 9.sp),
                                            color = hCol,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(eng.detailFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Box(modifier = Modifier.weight(0.85f), contentAlignment = Alignment.Center) {
                                NeonColorPill(text = eng.category, color = catCol)
                            }
                            Box(modifier = Modifier.weight(0.75f), contentAlignment = Alignment.CenterEnd) {
                                NeonColorPill(text = if (engValid) "${"%.1f".format(eng.score0To10)}" else "ناموجود", color = col)
                            }
                        }
                        if (idx < displayed.lastIndex) HorizontalDivider(color = StormBorder.copy(alpha = 0.5f))
                    }
                }
            }

            // Simplified Technical-Only Heuristic Backtest (NOT equivalent to full live Tri-Brain system)
            item {
                val bt = analysis.backtest
                val pfText = if (bt.profitFactor.isFinite()) "%.2f".format(bt.profitFactor) else "—"
                val pfCol = if (bt.profitFactor.isFinite() && bt.profitFactor >= 1.1) BullEmeraldGlow else if (!bt.profitFactor.isFinite()) StormTextMuted else BearCrimsonGlow
                val expText = if (bt.expectancyPct.isFinite()) "%+.2f".format(bt.expectancyPct) + "%" else "—"
                val expCol = if (bt.expectancyPct.isFinite() && bt.expectancyPct >= 0) BullEmeraldGlow else if (!bt.expectancyPct.isFinite()) StormTextMuted else BearCrimsonGlow
                SectionHeader(
                    title = "${stringResource(R.string.section_backtest)} (فقط‌تکنیکال ساده)",
                    subtitle = "غیرمعادل سیستم زنده سه‌مغز · اولویت SL و کسر کارمزد ۰.۱۶٪"
                )
                Spacer(Modifier.height(4.dp))
                StormCard(borderColor = WarnAmber.copy(alpha = 0.35f)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBadge("تعداد معامله", "${bt.totalTrades}", StormTextPrimary, Modifier.weight(1f))
                            MetricBadge("وین‌ریت", "${"%.1f".format(bt.winRatePct)}%", if (bt.winRatePct >= 45.0) BullEmeraldGlow else WarnAmber, Modifier.weight(1f))
                            MetricBadge("Profit Factor", pfText, pfCol, Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBadge("بازده خالص", "${"%+.2f".format(bt.netReturnPct)}%", if (bt.netReturnPct >= 0) BullEmeraldGlow else BearCrimsonGlow, Modifier.weight(1f))
                            MetricBadge("حداکثر افت", "-${"%.1f".format(bt.maxDrawdownPct)}%", WarnAmber, Modifier.weight(1f))
                            MetricBadge("امید ریاضی", expText, expCol, Modifier.weight(1f))
                        }
                        if (bt.disclaimerFa.isNotBlank()) {
                            Text(bt.disclaimerFa, style = MaterialTheme.typography.labelSmall, color = WarnAmber)
                        }
                    }
                }
            }
        }

        // News & Fear/Greed Card
        item {
            val news = analysis.news
            SectionHeader(
                title = stringResource(R.string.section_news),
                subtitle = "منبع: ${news.source} · ترس و طمع: ${news.fearGreedIndex} (${news.fearGreedLabelFa})"
            )
            Spacer(Modifier.height(4.dp))
            StormCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScoreProgressBar(
                        label = "شاخص ترس و طمع بازار (${news.fearGreedLabelFa})",
                        score0To100 = news.fearGreedIndex.toDouble(),
                        color = when {
                            news.fearGreedIndex >= 60 -> BullEmerald
                            news.fearGreedIndex <= 40 -> BearCrimson
                            else -> WarnAmber
                        },
                        trailingText = "${news.fearGreedIndex}/100"
                    )
                    if (news.items.isEmpty()) {
                        Text("خبر تازه‌ای از سرویس اخبار دریافت نشد.", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                    } else {
                        news.items.take(4).forEach { item ->
                            val sCol = if (item.sentiment > 0.1) BullEmeraldGlow else if (item.sentiment < -0.1) BearCrimsonGlow else StormTextSecondary
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StormSurfaceElevated)
                                    .padding(10.dp)
                            ) {
                                Text(item.title, style = MaterialTheme.typography.bodySmall, color = StormTextPrimary)
                                Spacer(Modifier.height(2.dp))
                                Text("${item.source} · اثر خبری ${(item.impactScore * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = sCol)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MtfAlignmentTile(
    tf: com.stormsignal.app.domain.model.TimeframeAlignment,
    modifier: Modifier = Modifier
) {
    val col = when (tf.direction) {
        SignalDirection.LONG -> NeonEmerald
        SignalDirection.SHORT -> NeonMagenta
        SignalDirection.NEUTRAL -> NeonGold
    }
    val isMacro = tf.timeframe.equals("1w", ignoreCase = true)
    Surface(
        modifier = modifier.testTag("mtf_tile_${tf.timeframe}"),
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = if (isMacro) 1.5.dp else 1.1.dp,
            color = col.copy(alpha = if (isMacro) 0.72f else 0.52f)
        )
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(col.copy(alpha = if (isMacro) 0.18f else 0.14f), StormSurfaceElevated.copy(alpha = 0.92f))
                    )
                )
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tf.timeframe,
                    style = MonoNumberStyle.withNeonGlow(NeonCyan, 6f, 0.35f),
                    color = StormTextPrimary,
                    maxLines = 1
                )
                if (isMacro) {
                    Text(
                        text = "کلان",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = NeonCyan,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = when (tf.direction) {
                    SignalDirection.LONG -> "صعودی"
                    SignalDirection.SHORT -> "نزولی"
                    SignalDirection.NEUTRAL -> "خنثی"
                },
                style = MaterialTheme.typography.labelMedium.withNeonGlow(col, 9f, 0.55f),
                color = col,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text("RSI ${"%.0f".format(tf.rsi)}", style = MonoNumberStyle.copy(fontSize = 10.sp), color = StormTextSecondary, maxLines = 1)
            Text("ADX ${"%.0f".format(tf.adx)}", style = MonoNumberStyle.copy(fontSize = 10.sp), color = StormTextMuted, maxLines = 1)
        }
    }
}
