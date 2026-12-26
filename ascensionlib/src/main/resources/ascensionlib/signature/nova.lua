local color = "@COLOR" -- Wave colour
local core = "gold" -- Core colour
local shape = "@SHAPE" -- Particles
local charge = 16 -- Charge time (4 to 30)
local reach = 5 -- Wave size (1 to 7)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- everything is pulled in...
animate(user, "status")
for i = 1, charge do
  local r = 3 * (1 - i / charge) + 0.3
  dust(color, 1, circle(8, r, user, i * 0.04))
  dust(core, 1.2, burst(3, 0.3, user))
  show(shape, color, 1.4, circle(3, r, near(user, 0, r * 0.4), i * 0.07))
  if i % 4 == 0 then show("sparkle", core, 2, user) end
  wait(1)
end

-- ...and let go
sound("entity.generic.explode", 1.4, 0.6)
spark("explosion", user)
pop("sparkle", core, 2, user)
pop(shape, color, 2, user)
for i = 1, 8 do
  local r = reach * i / 8
  dust(color, 2, circle(26, r, user))
  dust(core, 1.2, circle(12, r * 0.8, near(user, 0, 0.5)))
  show(shape, color, 2, circle(8, r, near(user, 0, 0.3), i * 0.03))
  if i == 5 then
    impact()
    if not missed then
      animate(target, "recoil")
      spark(hit, target)
      sound(noise)
      pop(shape, color, 2, target)
    end
  end
  wait(1)
end
