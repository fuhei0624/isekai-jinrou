package com.example.isekaijinro.core;

public enum GameState {
    WAITING, // 待機中（設定や参加受付を行う時間）
    DAY,     // 昼フェーズ（クエスト出発・探索・討伐の時間）
    NIGHT    // 夜フェーズ（会議・暗殺・潜伏の時間）
}
