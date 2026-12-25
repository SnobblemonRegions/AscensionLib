local color = "@COLOR" -- Wave colour
local core = "gold" -- Core colour
local charge = 16 -- Charge time (4 to 30)
local reach = 5 -- Wave size (1 to 7)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- everything is pulled in...
animate(user, "status")
for i = 1, charge do
  local r = 3 * (1 - i / charge) + 0.3
  dust(color, 1, circle(10, r, user, i * 0.04))
  dust(core, 1.2, burst(3, 0.3, user))
  wait(1)
end

-- ...and let go
sound("entity.generic.explode", 1.4, 0.6)
spark("explosion", user)
for i = 1, 8 do
  dust(color, 2, circle(28, reach * i / 8, user))
  dust(core, 1.2, circle(14, reach * i / 8 * 0.8, near(user, 0, 0.5)))
  if i == 5 then
    impact()
    if not missed then
      animate(target, "recoil")
      spark(hit, target)
      sound(noise)
    end
  end
  wait(1)
end
