local color = "@COLOR" -- Storm colour
local dark = "navy" -- Second colour
local height = 4 -- Height (1.5 to 6)
local speed = 1 -- Spin speed (0.2 to 3)
local time = 30 -- Time (15 to 45)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- a funnel of wind closes around the target
animate(user, "special")
for i = 1, time do
  local grow = math.min(1, i / 12)
  for arm = 0, 2 do
    for k = 0, 5 do
      local h = k / 5
      local a = i * 0.35 * speed + arm * 2.09 + h * 2.5
      local r = (0.6 + h * 1.6) * (1.6 - 0.6 * grow)
      dust(arm == 0 and dark or color, 1.3, near(target, r * math.cos(a), h * height * grow - 0.7, r * math.sin(a)))
    end
  end
  if i % 8 == 0 then sound("entity.breeze.wind_burst", 0.8, 0.4) end
  if i == 14 then impact() end
  if i >= 14 and i % 6 == 0 and not missed then spark(hit, near(target, 0, random(-0.3, 0.6))) end
  wait(1)
end
if not missed then
  animate(target, "recoil")
  sound(noise)
end
