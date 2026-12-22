{ num: 90003, name: "Hammerfall", type: "Steel", category: "Physical", basePower: 80, accuracy: 100, pp: 5, priority: -1,
  flags: {contact: 1, protect: 1, mirror: 1}, target: "normal", secondary: null,
  basePowerCallback(pokemon, target, move) { return move.basePower + 20 * Math.max(0, pokemon.boosts.atk); } }
