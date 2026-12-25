local color = "@COLOR" -- Bolt colour
local glow = "white" -- Glow colour
local bolts = 4 -- Bolts (1 to 6)
local wild = 0.9 -- How jagged (0 to 2)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- one bolt: a jagged line from the sky to a place
local function bolt(place)
  local side, forward = random(-1, 1), random(-1, 1)
  local last = near(place, side, 7, forward)
  for i = 1, 6 do
    local left = 1 - i / 6
    local next = near(place, side * left + random(-wild, wild) * left, 7 * left, forward * left + random(-wild, wild) * left)
    dust(color, 1.6, line(5, last, next))
    dust(glow, 0.7, line(3, last, next))
    last = next
  end
end

animate(user, "special")
for i = 1, 10 do
  dust(color, 0.8, burst(3, 1, near(target, 0, 5)), 2, 0.3)
  wait(1)
end
for n = 1, bolts do
  if n < bolts then
    bolt(near(target, random(-2, 2), -0.6, random(-2, 2)))
    sound("entity.lightning_bolt.impact", random(1.2, 1.6), 0.4)
    wait(4)
  end
end
bolt(target)
impact()
sound("entity.lightning_bolt.thunder", 1.4, 0.5)
if not missed then
  animate(target, "recoil")
  spark(hit, target)
  sound(noise)
end
wait(1)
spark("electric_spark", burst(20, 1.2, target))
wait(6)
