local color = "@COLOR" -- Meteor colour
local trail = "gold" -- Trail colour
local shape = "@SHAPE" -- Particles
local size = 1.2 -- Meteor size (0.4 to 2)
local fall = 14 -- Fall time (6 to 30)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- a shadow warns of what is coming
local ground = near(target, 0, -0.6)
animate(user, "status")
for i = 1, 8 do
  dust("black", 0.7, circle(12, 1.6 - i * 0.12, ground))
  if i % 2 == 0 then show("sparkle", trail, 1 + i / 8, near(target, 2, 6, -5)) end
  wait(1)
end

-- it falls from above and behind the user, burning
for i = 1, fall do
  local left = 1 - i / fall
  local place = near(target, left * 2, left * 6, left * -5)
  dust(color, 2.2, burst(10, size * 0.5, place))
  show("stone", color, 2, place)
  show(shape, trail, 2, burst(3, size * 0.5, near(place, left * 0.3, 0.6, -0.4)))
  show("puff", "black", 1.4, near(place, left * 0.6, 1.2, -0.9))
  wait(1)
end
impact()
sound(noise, 0.7, 1)
sound("entity.generic.explode", 0.8, 0.6)
pop("stone", color, 2, target)
pop(shape, trail, 2, near(target, 0, 0.4))
if not missed then
  animate(target, "recoil")
  spark(hit, target)
end
for i = 1, 8 do
  dust(trail, 1.8, circle(18, i * 0.5, ground), 1, 0.1)
  show(shape, trail, 1.6, circle(6, i * 0.45, ground, i * 0.07))
  if i % 2 == 0 then show("puff", "silver", 2, circle(3, i * 0.4, ground, i * 0.11)) end
  wait(1)
end
