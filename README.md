# 異世界冒険者×人狼 (IsekaiJinro)

Minecraft Paper 1.21 / Java 21 用プラグイン。チャット履歴から完全再構築した一式です。

## ビルド方法（Claude Code デスクトップ版推奨）
このフォルダで以下を実行すると `target/IsekaiJinro.jar` ができます。
```
mvn package
```
できた `IsekaiJinro.jar` をサーバーの `plugins/` に入れて再起動してください。

## 構成（com.example.isekaijinro）
- IsekaiJinroPlugin … メインクラス（コマンド・リスナー登録）
- core … GameManager / GameState / TimeManager / RoomManager / ScoreboardManager
- player … PlayerData / PlayerManager
- role … Role / DemonActionManager
- quest … QuestType / ActiveQuest / QuestRegistry(47クエスト) / QuestManager
- economy … ShopManager / GuildReceptionManager / GuildAppraiserManager / MoneyTransferListener
- gui … HostConfigGUI / GuiListener / OpMenuManager
- item … ArtifactManager / LegendaryWeaponManager
- magic … MagicManager
- combat … DeathManager

## 注意
QuestManager.java はチャット履歴の全変更スニペットと既知インターフェースから再構成しています。
万一 `mvn package` でコンパイルエラーが出た場合は、その内容を Claude Code に貼れば即修正できます
（QuestManager 周辺が出やすい想定です）。
