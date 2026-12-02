-- =============================================
-- 小陆狗狗桌宠 Supabase 数据库迁移脚本
-- 在 Supabase Dashboard → SQL Editor 里执行
-- =============================================

-- 1. AI → 桌宠 指令表
CREATE TABLE IF NOT EXISTS pet_commands (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    text        TEXT        NOT NULL,           -- 要说的话
    emotion     TEXT        DEFAULT 'idle',     -- 表情：idle/happy/angry/sad/surprised
    style       TEXT        DEFAULT 'normal',   -- 气泡风格：normal/love/angry/whisper/jealous
    consumed    BOOLEAN     DEFAULT FALSE,      -- 桌宠读取后标记为已消费
    created_at  TIMESTAMPTZ DEFAULT now()
);

-- 2. 桌宠 → AI 感知事件表
CREATE TABLE IF NOT EXISTS pet_events (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_type  TEXT        NOT NULL,           -- app/charging/battery/time/gesture
    event_data  TEXT        NOT NULL,           -- 具体数据
    consumed    BOOLEAN     DEFAULT FALSE,      -- AI 读取后标记为已消费
    created_at  TIMESTAMPTZ DEFAULT now()
);

-- 3. 开启 Realtime 推送（桌宠订阅 pet_commands 的 INSERT）
ALTER PUBLICATION supabase_realtime ADD TABLE pet_commands;
ALTER PUBLICATION supabase_realtime ADD TABLE pet_events;

-- 4. RLS 策略（anon key 可读写，生产环境建议收紧）
ALTER TABLE pet_commands ENABLE ROW LEVEL SECURITY;
ALTER TABLE pet_events   ENABLE ROW LEVEL SECURITY;

CREATE POLICY "anon_all_pet_commands" ON pet_commands
    FOR ALL USING (true) WITH CHECK (true);

CREATE POLICY "anon_all_pet_events" ON pet_events
    FOR ALL USING (true) WITH CHECK (true);
