local color = "@COLOR" -- Blade colour
local edge = "white" -- Edge colour
local shape = "@SHAPE" -- Particles
local cuts = 3 -- Cuts (1 to 5)
local size = 2 -- Cut size (0.8 to 3)
local hit = "@HIT" -- Hit effect
local noise = "@SOUND" -- Hit sound

-- a dash that leaves a streak behind
animate(user, "physical")
for i = 1, 4 do
  dust(edge, 0.8, line(8, at(i / 4 - 0.25), at(i / 4 - 0.1)), 1, 0.1)
  show(shape, color, 1.4, at(i / 4 - 0.2, 0, random(-0.3, 0.5)))
  show("puff", "silver", 1, at(i / 4 - 0.2, 0, -0.6))
  wait(1)
end

for cut = 1, cuts do
  local lean = cut % 2 == 0 and 1 or -1
  sound("entity.player.attack.sweep", 0.8 + cut * 0.15, 0.7)
  -- each cut is an arc drawn over three ticks
  for part = 0, 2 do
    for i = 0, 7 do
      local a = (part * 8 + i) / 23 * 2 - 1
      local bend = 0.6 * (1 - a * a)
      dust(color, 1.5, near(target, a * size * lean, a * size * 0.7, -bend))
      dust(edge, 0.7, near(target, a * size * lean, a * size * 0.7 + 0.12, -bend - 0.1))
      if i % 3 == 0 then show(shape, color, 1.6, near(target, a * size * lean, a * size * 0.7, -bend - 0.2)) end
    end
    wait(1)
  end
  if cut == 1 then impact() end
  if not missed then
    spark(hit, burst(1, 0.5, target))
    pop("sparkle", edge, 2, target)
  end
  wait(2)
end
if not missed then
  animate(target, "recoil")
  sound(noise)
  pop(shape, color, 2, target)
  wait(6)
end
