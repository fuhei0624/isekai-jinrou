const fs = require("fs");
const path = require("path");
const http = require("http");
const {
  Client,
  GatewayIntentBits,
  ChannelType,
  PermissionsBitField,
  REST,
  Routes,
  SlashCommandBuilder,
} = require("discord.js");

const CONFIG_PATH = path.join(__dirname, "config.json");
const LINKS_PATH = path.join(__dirname, "links.json");
const CHANNELS_PATH = path.join(__dirname, "channels.json");

if (!fs.existsSync(CONFIG_PATH)) {
  console.error("[ERROR] config.json が見つかりません。");
  process.exit(1);
}

const config = JSON.parse(fs.readFileSync(CONFIG_PATH, "utf8"));
if (!config.token || config.token.includes("YOUR_DISCORD_BOT_TOKEN")) {
  console.error("[ERROR] config.json の token に Discord Bot トークンを設定してください！");
  process.exit(1);
}

function loadJson(file, fallback) {
  try {
    if (fs.existsSync(file)) return JSON.parse(fs.readFileSync(file, "utf8"));
  } catch {}
  return fallback;
}

function saveJson(file, data) {
  fs.writeFileSync(file, JSON.stringify(data, null, 2), "utf8");
}

// mcNameLower -> discordUserId
let links = loadJson(LINKS_PATH, {});
// { guildId, categoryId, LOBBY, SPECTATOR, RAID, QUEST_1..QUEST_6 }
let channels = loadJson(CHANNELS_PATH, {});

const client = new Client({
  intents: [
    GatewayIntentBits.Guilds,
    GatewayIntentBits.GuildVoiceStates,
    GatewayIntentBits.GuildMembers,
  ],
});

const slashCommands = [
  new SlashCommandBuilder()
    .setName("setupvc")
    .setDescription("異世界人狼用のVCチャンネル（ロビー・観戦・魔王戦・クエスト部屋1〜6）を自動作成します")
    .setDefaultMemberPermissions(PermissionsBitField.Flags.ManageChannels),
  new SlashCommandBuilder()
    .setName("link")
    .setDescription("あなたのDiscordアカウントとマイクラIDを紐付けます")
    .addStringOption((opt) =>
      opt.setName("mcid").setDescription("マイクラのプレイヤーID（例: Fuhei_0624）").setRequired(true)
    ),
  new SlashCommandBuilder()
    .setName("unlink")
    .setDescription("マイクラIDとの紐付けを解除します"),
  new SlashCommandBuilder()
    .setName("links")
    .setDescription("現在紐付けされているプレイヤー一覧を表示します"),
  new SlashCommandBuilder()
    .setName("vcreset")
    .setDescription("VC内の全員のミュートを解除し、ロビーVCへ戻します")
    .setDefaultMemberPermissions(PermissionsBitField.Flags.MoveMembers),
].map((c) => c.toJSON());

// レート制限対策：Discord APIへのVC操作を直列キューで実行
let actionQueue = Promise.resolve();
function enqueue(fn) {
  actionQueue = actionQueue.then(fn).catch((err) => {
    console.warn("[VC Action Warn]", err?.message || err);
  });
}

// 直前に適用した状態をキャッシュ（変化がないときはAPIを叩かない）
const lastApplied = new Map(); // discordUserId -> "channelId|mute|deaf"

async function getTargetGuild() {
  const gid = channels.guildId || config.guildId;
  if (gid && !String(gid).includes("YOUR_")) {
    try {
      return await client.guilds.fetch(gid);
    } catch {}
  }
  return client.guilds.cache.first() || null;
}

function resolveDiscordId(guild, mcName) {
  const key = mcName.toLowerCase();
  if (links[key]) return links[key];
  // 未リンクでもDiscord表示名/ユーザー名がマイクラIDと一致していれば自動マッチ
  const member = guild.members.cache.find(
    (m) =>
      m.user.username.toLowerCase() === key ||
      (m.nickname && m.nickname.toLowerCase() === key) ||
      (m.user.globalName && m.user.globalName.toLowerCase() === key)
  );
  return member ? member.id : null;
}

async function applySync(payload) {
  if (!client.isReady()) return;
  if (!channels.LOBBY) return; // /setupvc 未実行

  const guild = await getTargetGuild();
  if (!guild) return;

  const players = Array.isArray(payload.players) ? payload.players : [];
  for (const p of players) {
    if (!p || !p.mc) continue;
    const discordId = resolveDiscordId(guild, p.mc);
    if (!discordId) continue;

    let member = guild.members.cache.get(discordId);
    if (!member) {
      try {
        member = await guild.members.fetch(discordId);
      } catch {
        continue;
      }
    }
    if (!member.voice || !member.voice.channelId) {
      // VCに参加していない人は触らない
      lastApplied.delete(discordId);
      continue;
    }

    const targetChannelId = channels[p.zone] || channels.LOBBY;
    const wantMute = Boolean(p.mute);
    const wantDeaf = Boolean(p.deaf);
    const sig = `${targetChannelId}|${wantMute}|${wantDeaf}`;

    const curChannel = member.voice.channelId;
    const curMute = Boolean(member.voice.serverMute);
    const curDeaf = Boolean(member.voice.serverDeaf);

    if (
      lastApplied.get(discordId) === sig &&
      curChannel === targetChannelId &&
      curMute === wantMute &&
      curDeaf === wantDeaf
    ) {
      continue;
    }
    lastApplied.set(discordId, sig);

    enqueue(async () => {
      try {
        const fresh = await guild.members.fetch(discordId);
        if (!fresh.voice || !fresh.voice.channelId) return;

        if (fresh.voice.channelId !== targetChannelId) {
          await fresh.voice.setChannel(targetChannelId);
        }
        if (Boolean(fresh.voice.serverMute) !== wantMute) {
          await fresh.voice.setMute(wantMute, "IsekaiJinro phase sync");
        }
        if (Boolean(fresh.voice.serverDeaf) !== wantDeaf) {
          await fresh.voice.setDeaf(wantDeaf, "IsekaiJinro phase sync");
        }
      } catch (err) {
        lastApplied.delete(discordId);
        console.warn(`[VC Sync Failed: ${p.mc}]`, err?.message || err);
      }
    });
  }
}

client.once("ready", async () => {
  console.log(`[READY] Logged in as ${client.user.tag}`);
  const rest = new REST({ version: "10" }).setToken(config.token);
  try {
    const guild = await getTargetGuild();
    if (guild) {
      await rest.put(Routes.applicationGuildCommands(client.user.id, guild.id), {
        body: slashCommands,
      });
      console.log(`[COMMANDS] Registered slash commands in guild: ${guild.name} (${guild.id})`);
    } else {
      await rest.put(Routes.applicationCommands(client.user.id), { body: slashCommands });
      console.log("[COMMANDS] Registered global slash commands");
    }
  } catch (err) {
    console.error("[COMMANDS ERROR]", err);
  }
});

client.on("interactionCreate", async (interaction) => {
  if (!interaction.isChatInputCommand()) return;

  if (interaction.commandName === "setupvc") {
    await interaction.deferReply({ ephemeral: true });
    const guild = interaction.guild;
    try {
      const category = await guild.channels.create({
        name: "⚔ 異世界人狼 VC",
        type: ChannelType.GuildCategory,
      });

      const makeVc = async (name) =>
        guild.channels.create({
          name,
          type: ChannelType.GuildVoice,
          parent: category.id,
        });

      const lobby = await makeVc("🏰 ロビー");
      const spectator = await makeVc("💀 観戦・霊界");
      const raid = await makeVc("⚔ 魔王戦・襲撃");
      const q1 = await makeVc("🗺 クエスト部屋-1");
      const q2 = await makeVc("🗺 クエスト部屋-2");
      const q3 = await makeVc("🗺 クエスト部屋-3");
      const q4 = await makeVc("🗺 クエスト部屋-4");
      const q5 = await makeVc("🗺 クエスト部屋-5");
      const q6 = await makeVc("🗺 クエスト部屋-6");

      channels = {
        guildId: guild.id,
        categoryId: category.id,
        LOBBY: lobby.id,
        SPECTATOR: spectator.id,
        RAID: raid.id,
        QUEST_1: q1.id,
        QUEST_2: q2.id,
        QUEST_3: q3.id,
        QUEST_4: q4.id,
        QUEST_5: q5.id,
        QUEST_6: q6.id,
      };
      saveJson(CHANNELS_PATH, channels);

      await interaction.editReply(
        "✅ 異世界人狼用のVCチャンネルを作成・登録しました！\n" +
          "参加者は `/link マイクラID` で紐付けてから `🏰 ロビー` VCに入ってください。\n" +
          "・**昼**: ロビー／各クエスト部屋へ自動移動\n" +
          "・**夜**: 生存者は自動でVCミュート＆スピーカーミュート（会話不可）\n" +
          "・**死亡/観戦**: `💀 観戦・霊界` VCへ自動移動"
      );
    } catch (err) {
      await interaction.editReply("❌ VC作成に失敗しました（Botに「チャンネルの管理」「メンバーを移動」「メンバーをミュート」「メンバーのスピーカーをミュート」権限があるか確認してください）: " + err.message);
    }
    return;
  }

  if (interaction.commandName === "link") {
    const mcid = interaction.options.getString("mcid", true).trim();
    const key = mcid.toLowerCase();
    // 同じDiscordユーザーの古い紐付けを削除
    for (const [k, v] of Object.entries(links)) {
      if (v === interaction.user.id) delete links[k];
    }
    links[key] = interaction.user.id;
    saveJson(LINKS_PATH, links);
    lastApplied.delete(interaction.user.id);
    await interaction.reply({
      content: `✅ マイクラID **${mcid}** と <@${interaction.user.id}> を紐付けました！`,
      ephemeral: true,
    });
    return;
  }

  if (interaction.commandName === "unlink") {
    let removed = false;
    for (const [k, v] of Object.entries(links)) {
      if (v === interaction.user.id) {
        delete links[k];
        removed = true;
      }
    }
    saveJson(LINKS_PATH, links);
    lastApplied.delete(interaction.user.id);
    await interaction.reply({
      content: removed ? "✅ 紐付けを解除しました。" : "紐付けは登録されていませんでした。",
      ephemeral: true,
    });
    return;
  }

  if (interaction.commandName === "links") {
    const entries = Object.entries(links);
    if (entries.length === 0) {
      await interaction.reply({ content: "まだ誰も紐付けしていません。`/link マイクラID` で登録できます。", ephemeral: true });
      return;
    }
    const lines = entries.map(([mc, uid]) => `• \`${mc}\` → <@${uid}>`);
    await interaction.reply({ content: "**🔗 紐付け一覧**\n" + lines.join("\n"), ephemeral: true });
    return;
  }

  if (interaction.commandName === "vcreset") {
    await interaction.deferReply({ ephemeral: true });
    const guild = interaction.guild;
    const managedIds = new Set(
      [channels.LOBBY, channels.SPECTATOR, channels.RAID, channels.QUEST_1, channels.QUEST_2, channels.QUEST_3, channels.QUEST_4, channels.QUEST_5, channels.QUEST_6].filter(Boolean)
    );
    let count = 0;
    for (const vs of guild.voiceStates.cache.values()) {
      if (!vs.channelId || !managedIds.has(vs.channelId)) continue;
      const member = vs.member;
      if (!member) continue;
      try {
        if (vs.serverMute) await member.voice.setMute(false, "vcreset");
        if (vs.serverDeaf) await member.voice.setDeaf(false, "vcreset");
        if (channels.LOBBY && vs.channelId !== channels.LOBBY) {
          await member.voice.setChannel(channels.LOBBY);
        }
        lastApplied.delete(member.id);
        count++;
      } catch {}
    }
    await interaction.editReply(`✅ ${count}名のミュートを解除し、ロビーVCへ戻しました。`);
  }
});

// Minecraft プラグインからの同期HTTPサーバー (127.0.0.1:25580)
const port = Number(config.port || 25580);
const secret = String(config.secret || "isekai-vc-secret");

const server = http.createServer((req, res) => {
  if (req.method === "POST" && req.url === "/sync") {
    if (req.headers["x-isekai-secret"] !== secret) {
      res.writeHead(403);
      res.end("forbidden");
      return;
    }
    let body = "";
    req.on("data", (chunk) => {
      body += chunk;
      if (body.length > 100_000) req.destroy();
    });
    req.on("end", () => {
      try {
        const data = JSON.parse(body);
        applySync(data);
        res.writeHead(200);
        res.end("ok");
      } catch {
        res.writeHead(400);
        res.end("bad json");
      }
    });
    return;
  }
  res.writeHead(200);
  res.end("isekai-jinro-vc-bot running");
});

server.listen(port, "127.0.0.1", () => {
  console.log(`[HTTP] Listening for Minecraft plugin on http://127.0.0.1:${port}/sync`);
});

client.login(config.token);
