package com.example.isekaijinro.core;

public enum GameState {
    WAITING, // 待機中（設定や参加受付を行う時間）
    DAY,     // 昼フェーズ（クエスト探索・育成・暗殺警戒）
    NIGHT,   // 夜フェーズ（ハイリスク夜クエスト・魔族暗躍）
    RAID     // 最終決戦（ギルドゲージ100%で発動する魔王レイド戦）
}
