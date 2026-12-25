local first = "@COLOR" -- First colour
local second = "white" -- Second colour
local radius = 0.9 -- Radius (0.2 to 2.5)
local turns = 3 -- Turns (1 to 8)
local time = 16 -- Travel time (6 to 40)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- two strands wind around each other on the way to the target
animate(user, "special")
wait(4)
for i = 1, time do
  for step = 0, 3 do
    local t = (i - step / 4) / time
    local angle = t * turns * 2 * math.pi
    local r = radius * math.sin(t * math.pi) + 0.1
    dust(first, 1.3, at(t, r * math.cos(angle), 0.2 + r * math.sin(angle)))
    dust(second, 0.9, at(t, -r * math.cos(angle), 0.2 - r * math.sin(angle)))
  end
  wait(1)
end
impact()
if missed then return end
animate(target, "recoil")
spark(hit, target)
sound(noise)
for i = 1, 5 do
  dust(first, 1.4, ring(14, i * 0.4, target))
  dust(second, 1, circle(14, i * 0.4, target))
  wait(1)
end
