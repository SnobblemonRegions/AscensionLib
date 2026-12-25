local color = "@COLOR" -- Meteor colour
local trail = "orange" -- Trail colour
local size = 1.2 -- Meteor size (0.4 to 2)
local fall = 14 -- Fall time (6 to 30)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- a shadow warns of what is coming
animate(user, "status")
for i = 1, 8 do
  dust("black", 0.7, circle(14, 1.6 - i * 0.12, near(target, 0, -0.6)))
  wait(1)
end

-- it falls from above and behind the user
for i = 1, fall do
  local left = 1 - i / fall
  local place = near(target, left * 2, left * 7, left * -5)
  dust(color, 2, burst(12, size * 0.5, place))
  dust(trail, 1.4, near(place, left * 0.3, 0.6), 8, 0.3)
  wait(1)
end
impact()
sound(noise, 0.7, 1)
if not missed then
  animate(target, "recoil")
  spark(hit, target)
end
for i = 1, 8 do
  dust(trail, 1.8, circle(20, i * 0.5, near(target, 0, -0.6)), 1, 0.1)
  wait(1)
end
