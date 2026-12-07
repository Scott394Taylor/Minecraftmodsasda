"""Capitals Phase 3: the generator's seed and random numbers (docs/capitals/design.md 8.5).

    seed = FNV-1a-64("<pack name>|<pack version>|<government>|<building>|<level>|<generator version>")
    rng  = SplitMix64(seed + attempt)

The Java port (capital/gen/GenRandom.java, for runtime generation in Phase 7) gives the same numbers; both are checked
against tools/capitalgen/vectors.json. SplitMix64's next value equals java.util.SplittableRandom(seed).nextLong().
"""

MASK = (1 << 64) - 1
FNV_OFFSET = 0xCBF29CE484222325
FNV_PRIME = 0x100000001B3
GOLDEN_GAMMA = 0x9E3779B97F4A7C15


def fnv1a64(text):
    h = FNV_OFFSET
    for b in text.encode("utf-8"):
        h ^= b
        h = (h * FNV_PRIME) & MASK
    return h


def seed_of(pack, version, government, building, level, generator):
    return fnv1a64(f"{pack}|{version}|{government}|{building}|{level}|{generator}")


class SplitMix64:
    def __init__(self, seed):
        self.state = seed & MASK

    def next_long(self):
        """Unsigned 64-bit value."""
        self.state = (self.state + GOLDEN_GAMMA) & MASK
        z = self.state
        z = ((z ^ (z >> 30)) * 0xBF58476D1CE4E5B9) & MASK
        z = ((z ^ (z >> 27)) * 0x94D049BB133111EB) & MASK
        return z ^ (z >> 31)

    def next_int(self, bound):
        """0 <= n < bound: the top 31 bits modulo bound (bound >= 1)."""
        if bound < 1:
            raise ValueError("bound must be >= 1")
        return (self.next_long() >> 33) % bound

    def next_double(self):
        """0 <= d < 1 from the top 53 bits."""
        return (self.next_long() >> 11) * (1.0 / (1 << 53))

    def pick(self, items):
        return items[self.next_int(len(items))]

    def weighted(self, items, weights):
        """Index chosen with probability weight / total (weights > 0), one next_double."""
        total = sum(weights)
        r = self.next_double() * total
        for i, w in enumerate(weights):
            r -= w
            if r < 0:
                return items[i]
        return items[-1]
