local color = "@COLOR" -- Beam colour
local shine = "white" -- Core colour
local shape = "@SHAPE" -- Particles
local width = 1.4 -- Width (0.4 to 3)
local charge = 10 -- Charge time (0 to 20)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- gather light in front of the user
local mouth = near(user, 0, 0.3, 0.8)
animate(user, "special")
for i = 1, charge do
  local r = 1.8 * (1 - i / charge) + 0.2
  dust(color, 0.8, burst(3, r, mouth))
  show(shape, color, 1, circle(2, r, mouth, i * 0.13))
  if i % 3 == 0 then show("sparkle", shine, 1 + i / charge, mouth) end
  wait(1)
end
pop("sparkle", shine, 2, mouth)

-- the beam races across, and what it is made of races along
for i = 1, 6 do
  dust(color, width, line(12, mouth, at(i / 6)), 1, 0.05)
  dust(shine, width * 0.5, line(12, mouth, at(i / 6)))
  show(shape, color, width, spiral(6, 0.5, 1 + i * 0.1, mouth, at(i / 6)))
  wait(1)
end
impact()

if missed then return end
animate(target, "recoil")
spark(hit, target)
sound(noise)
pop(shape, color, 2, target)
pop("sparkle", shine, 2, target)
for i = 1, 6 do
  dust(color, width, ring(14, i * 0.35, target))
  show(shape, color, 2, burst(4, i * 0.3, target))
  wait(1)
end
