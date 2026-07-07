package com.example.ballz.ui

import androidx.compose.ui.geometry.Offset

/**
 * State representing an individual ball.
 */
data class BallState(
    val id: Int,
    val position: Offset,
    val velocity: Offset,
    val isMoving: Boolean = false,
    val isReturned: Boolean = false
)

/**
 * State representing a rectangular block in the grid.
 */
data class BlockState(
    val id: String,
    val row: Int,
    val col: Int,
    val hp: Int,
    val maxHp: Int
)

/**
 * The master game state container.
 */
data class GameState(
    val screenWidth: Float = 0f,
    val screenHeight: Float = 0f,
    val ballRadius: Float = 16f,
    val isGameInitialized: Boolean = false,
    
    // Aiming & multi-ball launching state
    val isDragging: Boolean = false,
    val dragAngle: Float = 90f,
    val totalBalls: Int = 1,
    val balls: List<BallState> = emptyList(),
    val isShootingActive: Boolean = false,
    val ballsToLaunchLeft: Int = 0,
    val launchDelayCounter: Int = 0,
    
    // Blocks grid properties
    val blocks: List<BlockState> = emptyList(),
    val colsCount: Int = 6,
    val blockHeight: Float = 0f,
    val blockWidth: Float = 0f,
    val gridTopMargin: Float = 180f,
    
    // Game stats & status
    val currentLevel: Int = 1,
    val score: Int = 0,
    val isGameOver: Boolean = false
) {
    // The visual anchor where the balls are kept/launched from at the bottom
    val ballPosition: Offset
        get() = Offset(screenWidth / 2f, screenHeight - ballRadius - 60f)
}
