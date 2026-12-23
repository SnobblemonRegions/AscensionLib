{ num: 90001, name: "Grand Alignment", type: "Psychic", category: "Special", basePower: 160, accuracy: 100, pp: 5, priority: 0,
  flags: {protect: 1, charge: 1, metronome: 0}, target: "normal", secondary: null,
  onTryMove(attacker, defender, move) {
    if (attacker.removeVolatile(move.id)) return;
    this.add('-prepare', attacker, move.name);
    this.boost({spa: 1, spd: 1}, attacker, attacker, move);
    if (!this.runEvent('ChargeMove', [attacker, defender, move])) return;
    attacker.addVolatile('twoturnmove', defender);
    return null;
  } }
