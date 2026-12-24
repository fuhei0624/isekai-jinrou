# 異世界冒険者×人狼 Discord VC 自動移動Bot

マイクラプラグイン（v2.7.7以降）と自動連携し、**昼は場所ごとにVCを分離、夜は生存者をVC不可（自動ミュート＆スピーカーミュート）、死亡者は観戦VCへ移動**させるBotです。参加者はMOD不要で普段のDiscordのまま遊べます。

## 初回セットアップ（3分）

### 1. Discord Bot を作成する
1. [Discord Developer Portal](https://discord.com/developers/applications) を開く
2. **「New Application」** → 名前（例: `異世界人狼VC`）を入力して作成
3. 左メニュー **「Bot」** → **「Reset Token」** でトークンをコピー
4. 同じ「Bot」ページの下にある **「Privileged Gateway Intents」** で **「SERVER MEMBERS INTENT」** を **ON** にして「Save Changes」
5. 左メニュー **「OAuth2」→「URL Generator」**：
   - Scopes: `bot` と `applications.commands` にチェック
   - Bot Permissions: `Manage Channels`（チャンネルの管理）、`Move Members`（メンバーを移動）、`Mute Members`（メンバーをミュート）、`Deafen Members`（メンバーのスピーカーをミュート）にチェック
   - 生成されたURLを開いて、遊びたいDiscordサーバーへBotを招待

### 2. `config.json` にトークンとサーバーIDを貼る
- `discord-vc-bot/config.json` をメモ帳などで開く
- `token` にコピーしたBotトークンを貼る
- `guildId` にDiscordサーバーのIDを貼る（※Discord設定→詳細設定→開発者モードON → サーバーアイコン右クリック「サーバーIDをコピー」）

### 3. Botを起動する
- `discord-vc-bot/start-bot.bat` をダブルクリック（初回だけ自動で `discord.js` をインストールします）

### 4. Discord上で1回だけ初期コマンドを打つ
- 主催者がDiscordのチャットで **`/setupvc`** を実行 → ロビー・観戦・魔王戦・クエスト部屋1〜6のVCが自動作成されます
- 各参加者は初回だけ **`/link マイクラID`**（例: `/link Fuhei_0624`）を実行して紐付け完了！
  （※Discordの表示名がマイクラIDと同じ人は `/link` なしでも自動認識します）

## 自動VCの挙動
- **待機中 / 試合終了**: 全員 `🏰 ロビー` VCへ移動＆ミュート解除
- **昼**: ロビーにいる人は `🏰 ロビー`、クエストに出た人は `🗺 クエスト部屋-1〜6`（同じクエストの仲間だけ会話可能）、襲撃戦は `⚔ 魔王戦・襲撃`
- **夜**: 生存者全員が自動で **サーバーミュート＆スピーカーミュート（VC不可）**
- **死亡 / 観戦者**: 昼夜問わず `💀 観戦・霊界` VCへ移動＆ミュート解除（観戦者同士で会話可能）
- **緊急リセット**: 万が一ミュートが残ったら Discord で `/vcreset` を打てば全員解除＆ロビー復帰
