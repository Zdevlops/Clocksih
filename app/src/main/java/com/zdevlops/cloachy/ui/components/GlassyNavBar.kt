package com.zdevlops.cloachy.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zdevlops.cloachy.model.MainTab
import com.zdevlops.cloachy.model.NavGlassStyle
import com.zdevlops.cloachy.ui.theme.AmberGlow
import com.zdevlops.cloachy.ui.theme.Taupe200

@Composable
fun GlassyNavBar(
    selectedTab: MainTab,
    navStyle: NavGlassStyle,
    hasAppUpdateBadge: Boolean = false,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs: List<MainTab> = remember { MainTab.values().toList() }
    val pillShape = RoundedCornerShape(28.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .shadow(20.dp, pillShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(pillShape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0x33BAE6FD),
                        Color(0xA60B1726)
                    )
                )
            )
            .border(1.dp, Color(0x487DD3FC), pillShape)
            .padding(horizontal = 8.dp)
    ) {
        val itemWidth = maxWidth / tabs.size
        val indicatorOffset by animateDpAsState(
            targetValue = itemWidth * selectedTab.index,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "navIndicatorSlide"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(itemWidth)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            if (navStyle == NavGlassStyle.SPOTLIGHT) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x7AE0F2FE),
                                        Color(0x267DD3FC),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .offset(y = (-14).dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0x5CE0F2FE),
                                    Color(0x26BAE6FD),
                                    Color(0x800A1624)
                                )
                            )
                        )
                        .border(1.5.dp, Color(0x85BAE6FD), CircleShape)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (tab in tabs) {
                val isSelected = tab == selectedTab
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.12f else 0.95f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "tabScale"
                )
                val iconOffsetY by animateDpAsState(
                    targetValue = if (isSelected && navStyle == NavGlassStyle.BUBBLE) (-10).dp else 0.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                    label = "tabIconLift"
                )

                val iconVector = when (tab) {
                    MainTab.MONITOR -> Icons.Rounded.ShowChart
                    MainTab.VISUAL -> Icons.Rounded.Tune
                    MainTab.FFLAG -> Icons.Rounded.Code
                    MainTab.PROFIL -> Icons.Rounded.Person
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .scale(scale)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(modifier = Modifier.offset(y = iconOffsetY)) {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = tab.label,
                            tint = if (isSelected) Color.White else Taupe200.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                        if (tab == MainTab.PROFIL && hasAppUpdateBadge) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 3.dp, y = (-2).dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(AmberGlow)
                                    .border(1.dp, Color.Black, CircleShape)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) Color.White else Taupe200.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}
