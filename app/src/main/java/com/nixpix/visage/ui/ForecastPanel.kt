package com.nixpix.visage.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nixpix.visage.model.DailyPoint
import com.nixpix.visage.model.HourlyPoint
import com.nixpix.visage.model.UiState
import com.nixpix.visage.model.WeatherData
import com.nixpix.visage.model.hourLabel
import com.nixpix.visage.model.weatherKind
import com.nixpix.visage.vm.VisageViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

@Composable
fun ForecastPanel(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    val weather = state.weather
    val subtitle = weather?.let { w ->
        w.region?.takeIf { it.isNotBlank() }?.let { "${w.location} · $it" } ?: w.location
    } ?: "Live forecast · Open-Meteo"

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp, bottom = 14.dp)
    ) {
        SheetHeader(
            title = "Forecast",
            subtitle = subtitle,
            onClose = { vm.closeOverlay() },
            trailing = {
                if (state.weatherLoading) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = VisageColors.BlueLight,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    GlassIconButton(
                        Icons.Rounded.Refresh, "Refresh forecast",
                        { vm.refreshWeather(false) }, size = 38.dp, iconSize = 18.dp
                    )
                }
            }
        )
        Spacer(Modifier.height(10.dp))

        when {
            weather == null && state.weatherLoading -> ForecastLoading()
            weather == null -> ForecastError(
                message = state.weatherError ?: "I couldn't load the forecast. Check your connection and try again.",
                onRetry = { vm.refreshWeather(false) }
            )
            else -> Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                if (state.weatherError != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x33FF8A73),
                        border = BorderStroke(1.dp, Color(0x55FF8A73)),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, null, tint = VisageColors.Coral, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                state.weatherError,
                                style = MaterialTheme.typography.bodySmall,
                                color = VisageColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                CurrentWeatherCard(weather)
                if (weather.hourly.isNotEmpty()) {
                    SectionLabel("Next 12 hours", Modifier.padding(top = 16.dp, bottom = 8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(weather.hourly) { point -> HourlyCard(point, weather.unitSymbol) }
                    }
                }
                if (weather.daily.isNotEmpty()) {
                    SectionLabel("7-day forecast", Modifier.padding(top = 18.dp, bottom = 8.dp))
                    DailyList(weather)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Forecast data by Open-Meteo.com · updated ${formatUpdated(weather.updatedAt)}" +
                        if (weather.isCached) " · showing saved forecast" else "",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.3.sp, fontSize = 9.5.sp),
                    color = VisageColors.TextDim,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ForecastLoading() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = VisageColors.BlueLight, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
        Spacer(Modifier.height(14.dp))
        Text("Reading the sky…", style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextSecondary)
    }
}

@Composable
private fun ForecastError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(62.dp).clip(CircleShape).background(Color(0x33FF8A73)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Warning, null, tint = VisageColors.Coral, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("The sky is hiding from me", style = MaterialTheme.typography.titleMedium, color = VisageColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = VisageColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(16.dp))
        PillButton("Try again", onRetry, filled = true, accent = VisageColors.Blue)
    }
}

@Composable
private fun CurrentWeatherCard(data: WeatherData) {
    GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, null, tint = VisageColors.BlueLight, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    data.location,
                    style = MaterialTheme.typography.titleMedium,
                    color = VisageColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (data.isCached) {
                    Text(
                        "SAVED",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp, fontSize = 8.5.sp),
                        color = VisageColors.BlueLight,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x334D86FF))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (!data.region.isNullOrBlank()) {
                Text(
                    data.region,
                    style = MaterialTheme.typography.bodySmall,
                    color = VisageColors.TextSecondary,
                    modifier = Modifier.padding(start = 20.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            "${data.temperature}",
                            fontSize = 62.sp,
                            fontWeight = FontWeight.Light,
                            color = VisageColors.TextPrimary,
                            lineHeight = 64.sp
                        )
                        Text(
                            data.unitSymbol,
                            fontSize = 21.sp,
                            color = VisageColors.BlueLight,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 10.dp, start = 2.dp)
                        )
                    }
                    Text(data.condition, style = MaterialTheme.typography.titleMedium, color = VisageColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "H ${data.high}${data.unitSymbol}   L ${data.low}${data.unitSymbol}  ·  Feels like ${data.feelsLike}${data.unitSymbol}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0x334D86FF), Color(0x0A4D86FF)))),
                    contentAlignment = Alignment.Center
                ) {
                    WeatherGlyph(data.kind, Modifier.size(74.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Humidity", "${data.humidity}%", Modifier.weight(1f))
                StatTile(
                    "Wind",
                    "${data.windSpeed} ${if (data.unitSymbol == "°F") "mph" else "km/h"}",
                    Modifier.weight(1f)
                )
                StatTile("Precip", "${data.precipProbability}%", Modifier.weight(1f))
            }
            if (data.sunrise != null || data.sunset != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (data.sunrise != null) {
                        Text("Sunrise", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.4.sp), color = VisageColors.TextDim)
                        Spacer(Modifier.width(5.dp))
                        Text(data.sunrise, style = MaterialTheme.typography.bodySmall, color = VisageColors.TextPrimary)
                    }
                    if (data.sunrise != null && data.sunset != null) Spacer(Modifier.width(18.dp))
                    if (data.sunset != null) {
                        Text("Sunset", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.4.sp), color = VisageColors.TextDim)
                        Spacer(Modifier.width(5.dp))
                        Text(data.sunset, style = MaterialTheme.typography.bodySmall, color = VisageColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x5510182B))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp, fontSize = 8.5.sp),
            color = VisageColors.TextDim
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
            color = VisageColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun HourlyCard(point: HourlyPoint, unitSymbol: String) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(shape)
            .background(if (point.isNow) Color(0xFF1D2E55) else Color(0x88131B2E))
            .border(1.dp, if (point.isNow) Color(0x664D86FF) else Color(0x14FFFFFF), shape)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (point.isNow) "Now" else hourLabel(point.time),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp, letterSpacing = 0.2.sp),
            color = if (point.isNow) VisageColors.BlueLight else VisageColors.TextSecondary,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        WeatherGlyph(weatherKind(point.weatherCode), Modifier.size(28.dp))
        Spacer(Modifier.height(4.dp))
        Text("${point.temperature}$unitSymbol", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), color = VisageColors.TextPrimary, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            if (point.precipProbability > 0) "${point.precipProbability}%" else "—",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp, fontSize = 9.sp),
            color = if (point.precipProbability >= 30) VisageColors.BlueLight else VisageColors.TextDim
        )
    }
}

@Composable
private fun DailyList(data: WeatherData) {
    val weekMin = data.daily.minOf { it.low }
    val weekMax = data.daily.maxOf { it.high }
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x88131B2E))
            .border(1.dp, Color(0x14FFFFFF), shape)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        data.daily.forEachIndexed { index, day ->
            DailyRow(day, weekMin, weekMax)
            if (index != data.daily.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
            }
        }
    }
}

@Composable
private fun DailyRow(day: DailyPoint, weekMin: Int, weekMax: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(76.dp)) {
            Text(
                day.dayLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = VisageColors.TextPrimary,
                maxLines = 1
            )
            Text(
                day.dateLabel,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp, fontSize = 9.sp),
                color = VisageColors.TextDim
            )
        }
        WeatherGlyph(weatherKind(day.weatherCode), Modifier.size(28.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            if (day.precipProbability > 0) "${day.precipProbability}%" else "",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp, fontSize = 9.sp),
            color = VisageColors.BlueLight,
            modifier = Modifier.width(32.dp)
        )
        Text(
            "${day.low}°",
            style = MaterialTheme.typography.bodySmall,
            color = VisageColors.TextSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(28.dp)
        )
        Spacer(Modifier.width(5.dp))
        TempRangeBar(day.low, day.high, weekMin, weekMax, Modifier.weight(1f).height(6.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            "${day.high}°",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = VisageColors.TextPrimary,
            modifier = Modifier.width(28.dp)
        )
    }
}

@Composable
private fun TempRangeBar(low: Int, high: Int, weekMin: Int, weekMax: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val span = (weekMax - weekMin).coerceAtLeast(1).toFloat()
        val startFrac = ((low - weekMin) / span).coerceIn(0f, 1f)
        val endFrac = ((high - weekMin) / span).coerceIn(0f, 1f)
        val h = size.height
        drawRoundRect(color = Color(0x22FFFFFF), cornerRadius = CornerRadius(h / 2f, h / 2f))
        val left = size.width * startFrac
        val right = max(left + h, size.width * endFrac)
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(VisageColors.BlueLight, VisageColors.Sunny, VisageColors.Coral),
                startX = 0f, endX = size.width
            ),
            topLeft = Offset(left, 0f),
            size = Size(right - left, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f)
        )
    }
}

private fun formatUpdated(timestamp: Long): String = try {
    SimpleDateFormat("h:mm a", Locale.US).format(Date(timestamp))
} catch (_: Throwable) {
    ""
}
