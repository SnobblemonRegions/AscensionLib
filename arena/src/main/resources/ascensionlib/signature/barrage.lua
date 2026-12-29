local color = "@COLOR" -- Shot colour
local shape = "@SHAPE" -- Particles
local shots = 6 -- Shots (1 to 12)
local size = 1.6 -- Shot size (0.4 to 3)
local gap = 3 -- Ticks between shots (1 to 4)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

animate(user, "special")
show("sparkle", "white", 2, near(user, 0, 0.4, 0.6))
wait(5)

-- one shot: it curves out to a side and comes back onto the target, with a trail behind it
local function shot(n)
  local side = random(-2, 2)
  local high = random(0.5, 2)
  wait(n * gap)
  for i = 1, 8 do
    local t = i / 8
    local bend = math.sin(t * math.pi)
    local place = at(t, side * bend, 0.3 + high * bend)
    show(shape, color, math.max(size, 1.3), place)
    dust(color, size * 0.7, place, 2, 0.1)
    wait(1)
  end
  -- the hit counts when the first shot lands
  if n == 0 then impact() end
  if not missed then
    local place = near(target, random(-0.4, 0.4), random(-0.3, 0.5))
    if n % 3 == 0 then spark(hit, place) end
    pop(shape, color, size, place)
    if n % 2 == 0 then sound(noise, random(0.9, 1.3), 0.6) end
  end
end

-- all shots fly at once, each starting a little later
local all = {}
for n = 0, shots - 1 do
  table.insert(all, function() shot(n) end)
end
together(all)
if not missed then animate(target, "recoil") end
