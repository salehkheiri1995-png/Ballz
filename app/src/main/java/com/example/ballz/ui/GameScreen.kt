package com.example.ballz.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun GameScreen(
    viewModel: GameViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val textMeasurer = rememberTextMeasurer()

    // Step 3 Game Loop: updates game state every 16ms (~60 FPS) when balls are moving
    LaunchedEffect(state.isShootingActive, state.isGameOver) {
        if (state.isShootingActive && !state.isGameOver) {
            while (true) {
                viewModel.updateGame()
                delay(16L)
            }
        }
    }

    // BoxWithConstraints is 100% reliable to get actual width/height immediately
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF101014)) // Elegant dark grey/black background
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()

        // Safely initialize screen sizes in the ViewModel as soon as they are available
        LaunchedEffect(width, height) {
            if (width > 0f && height > 0f) {
                viewModel.onScreenSizeChanged(width, height)
            }
        }

        if (state.isGameInitialized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state.isShootingActive, state.isGameOver) {
                        // Aiming gestures allowed only when game is initialized, balls are static, and game is active
                        if (!state.isShootingActive && !state.isGameOver) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    viewModel.onDragStart(offset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    viewModel.onDrag(change.position)
                                },
                                onDragEnd = {
                                    viewModel.onDragEnd()
                                },
                                onDragCancel = {
                                    viewModel.onDragEnd()
                                }
                            )
                        }
                    }
            ) {
                // Main Game Canvas
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // 1. Draw Step 8 Deadline Warning Line (Dotted red line just above the bottom launch pad)
                    val deadLineY = state.ballPosition.y - 100f
                    drawLine(
                        color = Color.Red.copy(alpha = 0.4f),
                        start = Offset(0f, deadLineY),
                        end = Offset(state.screenWidth, deadLineY),
                        strokeWidth = 3f
                    )

                    // 2. Draw Aiming Guideline Dots (Fades beautifully)
                    if (state.isDragging) {
                        val rad = Math.toRadians(state.dragAngle.toDouble())
                        val dirX = kotlin.math.cos(rad).toFloat()
                        val dirY = -kotlin.math.sin(rad).toFloat()

                        val dotCount = 18
                        val dotSpacing = 35f
                        val dotRadius = 6f

                        for (i in 1..dotCount) {
                            val dotX = state.ballPosition.x + dirX * i * dotSpacing
                            val dotY = state.ballPosition.y + dirY * i * dotSpacing

                            if (dotX in 0f..state.screenWidth && dotY in 0f..state.screenHeight) {
                                drawCircle(
                                    color = Color.White.copy(alpha = (0.8f - i * 0.04f).coerceIn(0.1f, 1.0f)),
                                    radius = dotRadius,
                                    center = Offset(dotX, dotY)
                                )
                            }
                        }
                    }

                    // 3. Draw Number Blocks (Step 4, 5, 10)
                    state.blocks.forEach { block ->
                        val blockLeft = block.col * state.blockWidth
                        val blockTop = state.gridTopMargin + block.row * state.blockHeight

                        // Dynamic colors based on HP ratio (Step 10)
                        val blockColor = getBlockColor(block.hp, block.maxHp)

                        // Draw rounded block rectangle
                        drawRoundRect(
                            color = blockColor,
                            topLeft = Offset(blockLeft + 4f, blockTop + 4f), // Spacing between blocks
                            size = Size(state.blockWidth - 8f, state.blockHeight - 8f),
                            cornerRadius = CornerRadius(10f, 10f)
                        )

                        // Draw hit points (HP) number inside the block (centered precisely)
                        val hpText = block.hp.toString()
                        val textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val textLayoutResult = textMeasurer.measure(text = hpText, style = textStyle)
                        val textWidth = textLayoutResult.size.width
                        val textHeight = textLayoutResult.size.height

                        val textX = blockLeft + (state.blockWidth - textWidth) / 2f
                        val textY = blockTop + (state.blockHeight - textHeight) / 2f

                        drawText(
                            textMeasurer = textMeasurer,
                            text = hpText,
                            topLeft = Offset(textX, textY),
                            style = textStyle
                        )
                    }

                    // 4. Draw Balls (Static baseline ball OR active moving balls)
                    if (!state.isShootingActive) {
                        // Show standard launcher ball
                        drawCircle(
                            color = Color(0xFF00E676), // Bright neon green for launcher ball
                            radius = state.ballRadius,
                            center = state.ballPosition
                        )
                    } else {
                        // Show all active balls
                        state.balls.forEach { ball ->
                            if (ball.isMoving) {
                                drawCircle(
                                    color = Color.White,
                                    radius = state.ballRadius,
                                    center = ball.position
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Game Header Overlay (Score, Level, Ball Counters)
        if (state.isGameInitialized) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp, start = 16.dp, end = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "SCORE",
                            color = Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.score.toString(),
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "STAGE",
                            color = Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.currentLevel.toString(),
                            color = Color(0xFFFFD54F),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "BALLS",
                            color = Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "x${state.totalBalls}",
                            color = Color(0xFF00E676),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // Simple aiming tip
                if (!state.isShootingActive && !state.isGameOver) {
                    Text(
                        text = "Drag to Aim • Release to Shoot",
                        color = Color.DarkGray,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // 6. Game Over Screen Overlay (Step 9)
        if (state.isGameOver) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(32.dp)
                ) {
                    Text(
                        text = "GAME OVER",
                        color = Color(0xFFE53935),
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "You survived ${state.currentLevel} stages!",
                        color = Color.LightGray,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Final Score: ${state.score}",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    Button(
                        onClick = { viewModel.restartGame() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00E676),
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(50.dp)
                    ) {
                        Text(
                            text = "PLAY AGAIN",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
