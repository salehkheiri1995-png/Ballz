package com.example.ballz.ui

import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Random
import java.util.UUID

class GameViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(GameState())
    val uiState: StateFlow<GameState> = _uiState.asStateFlow()

    private val random = Random()
    private val launchDelayTicks = 8 // ~128ms at 60 FPS (assuming 16ms update rate)

    /**
     * Called when the canvas size is determined or changed.
     */
    fun onScreenSizeChanged(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        
        _uiState.update { currentState ->
            if (currentState.screenWidth == width && currentState.screenHeight == height) {
                return@update currentState
            }

            val colCount = currentState.colsCount
            val bWidth = width / colCount
            val bHeight = bWidth * 0.7f // Perfect rectangle proportion

            val initialLevel = 1
            // Generate initial rows of blocks (at row index 0 and 1)
            val initialBlocks = if (currentState.blocks.isEmpty()) {
                generateRandomRow(0, initialLevel, colCount) + generateRandomRow(1, initialLevel, colCount)
            } else {
                currentState.blocks
            }

            val ballX = width / 2f
            val ballY = height - currentState.ballRadius - 60f
            val ballPos = Offset(ballX, ballY)

            currentState.copy(
                screenWidth = width,
                screenHeight = height,
                blockWidth = bWidth,
                blockHeight = bHeight,
                balls = listOf(
                    BallState(
                        id = 0,
                        position = ballPos,
                        velocity = Offset.Zero
                    )
                ),
                blocks = initialBlocks,
                isGameInitialized = true
            )
        }
    }

    /**
     * Start the dragging gesture for aiming.
     */
    fun onDragStart(position: Offset) {
        val currentState = _uiState.value
        if (currentState.isShootingActive || currentState.isGameOver || !currentState.isGameInitialized) return
        
        _uiState.update { it.copy(isDragging = true) }
        updateAim(position)
    }

    /**
     * Continue dragging to adjust aiming angle.
     */
    fun onDrag(position: Offset) {
        if (!_uiState.value.isDragging) return
        updateAim(position)
    }

    /**
     * Release drag: launches all collected balls sequentially.
     */
    fun onDragEnd() {
        if (!_uiState.value.isDragging) return
        
        _uiState.update { currentState ->
            // Speed of movement
            val speed = 25f
            val rad = Math.toRadians(currentState.dragAngle.toDouble())
            val vx = (speed * kotlin.math.cos(rad)).toFloat()
            val vy = (-speed * kotlin.math.sin(rad)).toFloat()
            val velocityVector = Offset(vx, vy)

            // Prepare sequential ball list
            val preparedBalls = (0 until currentState.totalBalls).map { index ->
                BallState(
                    id = index,
                    position = currentState.ballPosition,
                    velocity = velocityVector,
                    isMoving = false,
                    isReturned = false
                )
            }.toMutableList()

            // Launch the first ball immediately
            if (preparedBalls.isNotEmpty()) {
                preparedBalls[0] = preparedBalls[0].copy(isMoving = true)
            }

            currentState.copy(
                isDragging = false,
                isShootingActive = true,
                balls = preparedBalls,
                ballsToLaunchLeft = currentState.totalBalls - 1,
                launchDelayCounter = 0
            )
        }
    }

    /**
     * Primary physics and game update loop executed every frame (16ms).
     */
    fun updateGame() {
        val currentState = _uiState.value
        if (!currentState.isGameInitialized || currentState.isGameOver || !currentState.isShootingActive) return

        _uiState.update { state ->
            var nextBallsToLaunchLeft = state.ballsToLaunchLeft
            var nextLaunchDelayCounter = state.launchDelayCounter

            // 1. Launch next ball in queue after delay ticks
            val updatedBalls = state.balls.mapIndexed { index, ball ->
                val ballToLaunchIndex = state.totalBalls - nextBallsToLaunchLeft
                if (index == ballToLaunchIndex && nextBallsToLaunchLeft > 0) {
                    if (nextLaunchDelayCounter >= launchDelayTicks) {
                        ball.copy(isMoving = true)
                    } else {
                        ball
                    }
                } else {
                    ball
                }
            }.toMutableList()

            if (nextBallsToLaunchLeft > 0) {
                if (nextLaunchDelayCounter >= launchDelayTicks) {
                    nextLaunchDelayCounter = 0
                    nextBallsToLaunchLeft--
                } else {
                    nextLaunchDelayCounter++
                }
            }

            // 2. Physics movement & collisions for each ball
            val destroyedBlockIds = mutableSetOf<String>()
            val hitBlockHpReductions = mutableMapOf<String, Int>()

            for (i in updatedBalls.indices) {
                val ball = updatedBalls[i]
                if (!ball.isMoving) continue

                var nextPos = ball.position + ball.velocity
                var nextVel = ball.velocity

                val leftLimit = state.ballRadius
                val rightLimit = state.screenWidth - state.ballRadius
                val topLimit = state.ballRadius

                // Wall bounces (Left/Right)
                if (nextPos.x <= leftLimit) {
                    nextVel = Offset(kotlin.math.abs(nextVel.x), nextVel.y)
                    nextPos = Offset(leftLimit, nextPos.y)
                } else if (nextPos.x >= rightLimit) {
                    nextVel = Offset(-kotlin.math.abs(nextVel.x), nextVel.y)
                    nextPos = Offset(rightLimit, nextPos.y)
                }

                // Wall bounces (Top)
                if (nextPos.y <= topLimit) {
                    nextVel = Offset(nextVel.x, kotlin.math.abs(nextVel.y))
                    nextPos = Offset(nextPos.x, topLimit)
                }

                // Ball reaches bottom boundary (returned to safety)
                if (nextPos.y >= state.screenHeight) {
                    updatedBalls[i] = ball.copy(
                        position = state.ballPosition,
                        velocity = Offset.Zero,
                        isMoving = false,
                        isReturned = true
                    )
                    continue
                }

                // Check collision with grid blocks
                for (block in state.blocks) {
                    if (destroyedBlockIds.contains(block.id)) continue

                    val blockLeft = block.col * state.blockWidth
                    val blockRight = blockLeft + state.blockWidth
                    val blockTop = state.gridTopMargin + block.row * state.blockHeight
                    val blockBottom = blockTop + state.blockHeight

                    // Closest point on the block to the circle's center
                    val closestX = nextPos.x.coerceIn(blockLeft, blockRight)
                    val closestY = nextPos.y.coerceIn(blockTop, blockBottom)

                    val dx = nextPos.x - closestX
                    val dy = nextPos.y - closestY
                    val distSq = dx * dx + dy * dy

                    if (distSq < state.ballRadius * state.ballRadius) {
                        // Collision occurred! Register hit.
                        val currentReductions = hitBlockHpReductions.getOrDefault(block.id, 0)
                        hitBlockHpReductions[block.id] = currentReductions + 1

                        val remainingHp = block.hp - (currentReductions + 1)
                        if (remainingHp <= 0) {
                            destroyedBlockIds.add(block.id)
                        }

                        // Reflection calculations
                        val overlapX = state.ballRadius - kotlin.math.abs(dx)
                        val overlapY = state.ballRadius - kotlin.math.abs(dy)

                        if (closestX == blockLeft || closestX == blockRight) {
                            if (closestY == blockTop || closestY == blockBottom) {
                                // Hit corner: reflect based on shallowest intersection
                                if (overlapX < overlapY) {
                                    nextVel = Offset(-ball.velocity.x, ball.velocity.y)
                                } else {
                                    nextVel = Offset(ball.velocity.x, -ball.velocity.y)
                                }
                            } else {
                                nextVel = Offset(-ball.velocity.x, ball.velocity.y)
                            }
                        } else {
                            nextVel = Offset(ball.velocity.x, -ball.velocity.y)
                        }

                        break // Handle only one collision per ball per frame
                    }
                }

                updatedBalls[i] = ball.copy(
                    position = nextPos,
                    velocity = nextVel
                )
            }

            // Apply block HP reductions
            var scoreGain = 0
            val updatedBlocks = state.blocks.mapNotNull { block ->
                val reduction = hitBlockHpReductions[block.id] ?: 0
                if (reduction > 0) {
                    val newHp = block.hp - reduction
                    if (newHp <= 0) {
                        scoreGain++
                        null // Remove from list
                    } else {
                        block.copy(hp = newHp)
                    }
                } else {
                    block
                }
            }

            // 3. Round End detection (when all balls have successfully returned)
            val allReturned = updatedBalls.all { it.isReturned }

            if (allReturned) {
                // Shifting all remaining blocks down by one row height
                val shiftedBlocks = updatedBlocks.map { it.copy(row = it.row + 1) }

                // Check Game Over condition: block reaches or passes the lower deadline limit
                val deadLineY = state.ballPosition.y - 100f
                var gameOver = false
                for (block in shiftedBlocks) {
                    val blockBottom = state.gridTopMargin + block.row * state.blockHeight + state.blockHeight
                    if (blockBottom >= deadLineY) {
                        gameOver = true
                        break
                    }
                }

                if (gameOver) {
                    state.copy(
                        balls = updatedBalls.map { it.copy(isReturned = false, isMoving = false, position = state.ballPosition) },
                        isShootingActive = false,
                        isGameOver = true
                    )
                } else {
                    // Turn finished successfully -> Setup next turn
                    val nextLevel = state.currentLevel + 1
                    val newRow = generateRandomRow(0, nextLevel, state.colsCount)
                    val combinedBlocks = shiftedBlocks + newRow

                    val nextTotalBalls = state.totalBalls + 1
                    val nextBallsList = (0 until nextTotalBalls).map { index ->
                        BallState(
                            id = index,
                            position = state.ballPosition,
                            velocity = Offset.Zero,
                            isMoving = false,
                            isReturned = false
                        )
                    }

                    state.copy(
                        balls = nextBallsList,
                        totalBalls = nextTotalBalls,
                        blocks = combinedBlocks,
                        isShootingActive = false,
                        currentLevel = nextLevel,
                        score = state.score + scoreGain,
                        ballsToLaunchLeft = 0,
                        launchDelayCounter = 0
                    )
                }
            } else {
                // Round in progress
                state.copy(
                    balls = updatedBalls,
                    blocks = updatedBlocks,
                    score = state.score + scoreGain,
                    ballsToLaunchLeft = nextBallsToLaunchLeft,
                    launchDelayCounter = nextLaunchDelayCounter
                )
            }
        }
    }

    /**
     * Restarts the game, resetting level, balls count, score and blocks grid.
     */
    fun restartGame() {
        val currentState = _uiState.value
        if (currentState.screenWidth <= 0f) return

        val width = currentState.screenWidth
        val height = currentState.screenHeight
        val radius = currentState.ballRadius
        val colCount = currentState.colsCount

        val bWidth = width / colCount
        val bHeight = bWidth * 0.7f

        val initialLevel = 1
        val initialBlocks = generateRandomRow(0, initialLevel, colCount) + generateRandomRow(1, initialLevel, colCount)
        val ballPos = Offset(width / 2f, height - radius - 60f)

        _uiState.value = GameState(
            screenWidth = width,
            screenHeight = height,
            ballRadius = radius,
            isGameInitialized = true,
            totalBalls = 1,
            balls = listOf(
                BallState(
                    id = 0,
                    position = ballPos,
                    velocity = Offset.Zero
                )
            ),
            blocks = initialBlocks,
            currentLevel = initialLevel,
            score = 0,
            isGameOver = false,
            blockWidth = bWidth,
            blockHeight = bHeight
        )
    }

    /**
     * Math helper to adjust the aim angle.
     */
    private fun updateAim(touchPosition: Offset) {
        _uiState.update { currentState ->
            val dx = touchPosition.x - currentState.ballPosition.x
            val dy = touchPosition.y - currentState.ballPosition.y

            var angleDegrees = Math.toDegrees(kotlin.math.atan2(-dy, dx).toDouble()).toFloat()

            if (angleDegrees < 0f) {
                angleDegrees = if (angleDegrees < -90f) 170f else 10f
            } else {
                angleDegrees = angleDegrees.coerceIn(10f, 170f)
            }

            currentState.copy(dragAngle = angleDegrees)
        }
    }

    /**
     * Block generator that populates columns with random HP based on level.
     */
    private fun generateRandomRow(row: Int, currentLevel: Int, colsCount: Int): List<BlockState> {
        val newBlocks = mutableListOf<BlockState>()
        var spawnedAny = false

        for (col in 0 until colsCount) {
            // ~45% chance to spawn a block in each cell
            if (random.nextFloat() < 0.45f) {
                // Block HP is set randomly but proportional to current level
                val maxHp = if (currentLevel <= 2) currentLevel else random.nextInt(currentLevel) + (currentLevel / 2) + 1
                val safeHp = maxHp.coerceAtLeast(1)
                val id = UUID.randomUUID().toString()
                
                newBlocks.add(
                    BlockState(
                        id = id,
                        row = row,
                        col = col,
                        hp = safeHp,
                        maxHp = safeHp
                    )
                )
                spawnedAny = true
            }
        }

        // Guarantee at least one block to keep the game active
        if (!spawnedAny) {
            val col = random.nextInt(colsCount)
            val maxHp = currentLevel
            val id = UUID.randomUUID().toString()
            newBlocks.add(
                BlockState(
                    id = id,
                    row = row,
                    col = col,
                    hp = maxHp,
                    maxHp = maxHp
                )
            )
        }

        return newBlocks
    }
}
