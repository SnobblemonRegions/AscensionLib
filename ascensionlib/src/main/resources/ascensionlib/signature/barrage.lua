local color = "@COLOR" -- Shot colour
local shots = 6 -- Shots (1 to 12)
local size = 1.6 -- Shot size (0.4 to 3)
local gap = 3 -- Ticks between shots (1 to 4)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

animate(user, "special")
wait(5)

-- one shot: it curves out to a side and comes back onto the target
local function shot(n)
  local side = random(-2, 2)
  local high = random(0.5, 2)
  wait(n * gap)
  for i = 1, 8 do
    local t = i / 8
    local bend = math.sin(t * math.pi)
    dust(color, size, at(t, side * bend, 0.3 + high * bend), 2, 0.08)
    wait(1)
  end
  -- the hit counts when the first shot lands
  if n == 0 then impact() end
  if not missed then
    spark(hit, burst(1, 0.4, target))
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
