local color = "@COLOR" -- Storm colour
local dark = "navy" -- Second colour
local shape = "@SHAPE" -- Particles
local height = 4 -- Height (1.5 to 6)
local speed = 1 -- Spin speed (0.2 to 3)
local time = 30 -- Time (15 to 45)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- a funnel of wind closes around the target and whirls everything along
animate(user, "special")
for i = 1, time do
  local grow = math.min(1, i / 12)
  local function wall(turn, h)
    local a = i * 0.35 * speed + turn + h * 2.5
    local r = (0.6 + h * 1.6) * (1.6 - 0.6 * grow)
    return near(target, r * math.cos(a), h * height * grow - 0.7, r * math.sin(a))
  end
  for arm = 0, 2 do
    for k = 0, 4 do
      dust(arm == 0 and dark or color, 1.3, wall(arm * 2.09, k / 4))
    end
  end
  for k = 0, 3 do show(shape, k == 0 and dark or color, 1.6, wall(k * 1.57, (i * 0.09 + k * 0.25) % 1)) end
  if i % 3 == 0 then show("puff", "silver", 1.6, near(target, random(-1.4, 1.4), -0.6, random(-1.4, 1.4))) end
  if i % 8 == 0 then sound("entity.breeze.wind_burst", 0.8, 0.4) end
  if i == 14 then impact() end
  if i >= 14 and i % 6 == 0 and not missed then spark(hit, near(target, 0, random(-0.3, 0.6))) end
  wait(1)
end
pop(shape, color, 2, near(target, 0, height * 0.4))
if not missed then
  animate(target, "recoil")
  sound(noise)
  pop(shape, color, 2, target)
end
wait(8)
