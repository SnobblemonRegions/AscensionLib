local color = "@COLOR" -- Bolt colour
local glow = "white" -- Glow colour
local shape = "@SHAPE" -- Particles
local bolts = 4 -- Bolts (1 to 6)
local wild = 0.9 -- How jagged (0 to 2)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- one bolt: a jagged line from the sky to a place
local function bolt(place)
  local side, forward = random(-1, 1), random(-1, 1)
  local last = near(place, side, 6, forward)
  for i = 1, 6 do
    local left = 1 - i / 6
    local next = near(place, side * left + random(-wild, wild) * left, 6 * left, forward * left + random(-wild, wild) * left)
    dust(color, 1.6, line(5, last, next))
    dust(glow, 0.7, line(3, last, next))
    show("zap", color, 2, next)
    last = next
  end
  pop(shape, color, 2, place)
end

-- a dark cloud gathers
animate(user, "special")
for i = 1, 10 do
  show("puff", i % 2 == 0 and "black" or "silver", 2, circle(3, 1.2, near(target, 0, 2.6), i * 0.09))
  dust(color, 0.8, burst(3, 1, near(target, 0, 2.7)), 2, 0.3)
  if i % 3 == 0 then show("zap", color, 1.4, burst(2, 0.9, near(target, 0, 2.2))) end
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
  pop("sparkle", glow, 2, near(target, 0, 0.5))
end
for i = 1, 6 do
  wait(1)
  show("zap", color, 1.4, burst(4, 1.1, target))
  spark("electric_spark", burst(3, 1.2, target))
end
