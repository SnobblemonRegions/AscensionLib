local color = "@COLOR" -- Beam colour
local shine = "white" -- Core colour
local width = 1.4 -- Width (0.4 to 3)
local charge = 10 -- Charge time (0 to 20)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- gather light in front of the user
animate(user, "special")
for i = 1, charge do
  dust(color, 0.8, burst(4, 1.6 * (1 - i / charge) + 0.2, near(user, 0, 0.3, 0.8)))
  wait(1)
end

-- the beam races across
for i = 1, 6 do
  dust(color, width, line(12, near(user, 0, 0.3, 0.8), at(i / 6)), 1, 0.05)
  dust(shine, width * 0.5, line(12, near(user, 0, 0.3, 0.8), at(i / 6)))
  wait(1)
end
impact()

if missed then return end
animate(target, "recoil")
spark(hit, target)
sound(noise)
for i = 1, 6 do
  dust(color, width, ring(16, i * 0.35, target))
  wait(1)
end
