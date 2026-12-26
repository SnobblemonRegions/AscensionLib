local first = "@COLOR" -- First colour
local second = "white" -- Second colour
local shape = "@SHAPE" -- Particles
local radius = 0.9 -- Radius (0.2 to 2.5)
local turns = 3 -- Turns (1 to 8)
local time = 16 -- Travel time (6 to 40)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- two strands wind around each other on the way to the target
animate(user, "special")
for i = 1, 4 do
  show(shape, first, 1, circle(4, 1.2 - i * 0.2, user, i * 0.1))
  wait(1)
end
for i = 1, time do
  for step = 0, 2 do
    local t = (i - step / 3) / time
    local angle = t * turns * 2 * math.pi
    local r = radius * math.sin(t * math.pi) + 0.1
    local one = at(t, r * math.cos(angle), 0.2 + r * math.sin(angle))
    local two = at(t, -r * math.cos(angle), 0.2 - r * math.sin(angle))
    dust(first, 1.2, one)
    dust(second, 0.9, two)
    if step == 0 then
      show(shape, first, 2, one)
      show("sparkle", second, 1.4, two)
    end
  end
  wait(1)
end
impact()
if missed then return end
animate(target, "recoil")
spark(hit, target)
sound(noise)
pop(shape, first, 2, target)
pop("sparkle", second, 2, target)
for i = 1, 5 do
  dust(first, 1.4, ring(14, i * 0.4, target))
  dust(second, 1, circle(14, i * 0.4, target))
  show(shape, first, 1.6, ring(5, i * 0.35, target, i * 0.1))
  wait(1)
end
