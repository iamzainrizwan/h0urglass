# Python for interviews

## Lists and what they cost

A Python **list** is a dynamic array: a block of contiguous memory holding references to objects. That one fact explains almost every cost you are asked about. Indexing `lst[i]` is O(1) because the address is just a base plus an offset.

```python
lst = [10, 20, 30]
lst[1]        # 20, O(1)
len(lst)      # 3, O(1), stored
lst.append(40)
lst.pop()     # remove last, O(1)
```

Appending needs spare room at the end. A list does not grow by one slot each time. When it is full, it allocates a bigger array (roughly 1.125 times the size in CPython, plus a bit), copies everything across, then writes the new item. The extra capacity is called **over-allocation**.

![list over-allocation](img/py-overalloc.png)

Most appends just write into a spare slot: O(1). Occasionally one append triggers a resize that copies n items: O(n). Because resizes get rarer as the list grows, the copying averages out to a constant per append. This is **amortised** O(1): the cost per operation averaged over a long sequence, not the cost of every single call.

Now the opposite end. `lst.insert(0, x)` has to make room at index 0, so every existing element shifts one place right. That is n moves, so O(n). `lst.pop(0)` and `del lst[0]` are the same in reverse: everything shifts left.

```python
lst = [1, 2, 3]
lst.insert(0, 0)   # [0, 1, 2, 3], O(n)
lst.pop(0)         # 0, O(n) shift left
```

Inserting or deleting in the middle is O(n) too, since the tail has to move. Only the end is cheap. If you need the front to be cheap as well, use a `deque` (see the collections section).

Membership with `in` on a list is a linear scan. Python compares your value to each element in turn and stops at the first match.

```python
nums = [5, 2, 9, 4]
9 in nums     # True, scans 3 items
7 in nums     # False, scans all 4
```

That is **O(n)**. A list has no idea whether it is sorted, so `in` never binary-searches, even if the list happens to be in order. If you want O(log n) on a sorted list, you must call `bisect` yourself. A very common slow solution is calling `x in some_list` inside a loop, which makes the whole thing O(n^2). Put the items in a set first.

| Operation | Cost |
|---|---|
| `lst[i]` | O(1) |
| `lst.append(x)` | O(1) amortised |
| `lst.pop()` | O(1) |
| `lst.insert(0, x)` | O(n) |
| `lst.pop(0)` | O(n) |
| `x in lst` | O(n) |
| `lst.sort()` | O(n log n) |

## Slicing and copying

A **slice** `lst[a:b]` takes items from index a up to but not including b. Omitted ends mean the start or the end. Negative indices count from the back. A third number is the **step**.

```python
s = [0, 1, 2, 3, 4, 5]
s[1:4]    # [1, 2, 3]
s[:2]     # [0, 1]
s[-2:]    # [4, 5]
s[::2]    # [0, 2, 4]
s[::-1]   # [5, 4, 3, 2, 1, 0]
```

Slicing always builds a **new list** and copies the references in it. So a slice of k items costs O(k) in time and space. That includes `lst[::-1]`: a step of -1 walks the whole list backwards and writes a new reversed list, so it is O(n) time and O(n) space. It does not change the original and it is not O(1).

If you want to reverse in place, use `lst.reverse()`, which swaps items within the existing list and returns `None`. Compare with `reversed(lst)`, which gives a lazy iterator and copies nothing.

```python
a = [1, 2, 3]
b = a[::-1]     # new list [3, 2, 1]
a.reverse()     # a is now [3, 2, 1]
```

Because a slice makes a copy, it is also the old way to copy a whole list: `a[:]`. The modern spelling is `a.copy()` or `list(a)`. All three are **shallow copies**: a new outer list, but the items inside are the same objects. That matters for nested lists, covered in the next two sections.

A classic trap in interview code: slicing inside a recursive function (`f(arr[1:])`) copies on every call, turning an O(n) idea into O(n^2). Pass indices instead.

Slice bounds never raise an error when they overshoot: `[1, 2][5:9]` is just `[]`. Single indexing does raise `IndexError`.

## Names, objects and references

In Python a variable is a **name** attached to an object. Assignment never copies the object, it just points the name at it. This is the single most important idea for avoiding odd bugs.

```python
a = [1]
b = a
b.append(2)
print(a)    # [1, 2]
```

Here `b = a` copied the **reference**, not the list. There is still one list object, and two names point to it. The append goes through b, but the object is shared, so a sees it. This is called **aliasing**.

![two names, one list](img/py-alias.png)

To get an independent list, copy it. After `b = a.copy()` (or `a[:]`, or `list(a)`) there are two list objects.

```python
a = [1]
b = a.copy()
b.append(2)
print(a)    # [1]
print(b)    # [1, 2]
```

The same applies when you pass arguments. A function receives a reference to the caller's object, so if the function mutates a list parameter, the caller sees the change. If it **rebinds** the name (`x = [9]`), only the local name moves.

```python
def grow(x):
    x.append(0)    # mutates caller's list
def swap(x):
    x = [9]        # local rebind only
```

Shallow copies bite with nested lists. The outer list is new, but the inner lists are shared.

```python
g = [[0] * 2] * 3
g[0][0] = 1
print(g)   # [[1, 0], [1, 0], [1, 0]]
```

`[[0] * 2] * 3` repeats one reference to the same inner list three times. For a grid, always build the rows separately.

```python
g = [[0] * 2 for _ in range(3)]
```

For a fully independent nested copy use `copy.deepcopy(x)`. It is slower, but it recurses into every container.

## Mutable and immutable types

An object is **mutable** if it can change after creation, and **immutable** if not. Knowing which is which decides how aliasing behaves and what can be a dict key.

| Mutable | Immutable |
|---|---|
| `list` | `int`, `float`, `bool` |
| `dict` | `str`, `bytes` |
| `set` | `tuple`, `frozenset` |

Operations on immutables always build a new object. `s += "x"` on a string creates a new string and rebinds `s`. Building a long string with `+=` in a loop can therefore be O(n^2); collect pieces in a list and `"".join(parts)` at the end.

```python
parts = []
for ch in "abc":
    parts.append(ch.upper())
"".join(parts)    # "ABC"
```

A **tuple** is immutable, but only shallowly. The tuple cannot change which objects it holds, yet if one of them is a list, that list can still change.

```python
t = ([1], 2)
t[0].append(9)    # fine: t is ([1, 9], 2)
t[1] = 5          # TypeError
```

Augmented assignment is a subtle case. For lists, `a += [x]` extends the list in place (same object, so aliases see it), whereas `a = a + [x]` builds a new list and rebinds only `a`. For ints and tuples `+=` always rebinds, because they cannot change.

## Mutable default arguments

Default values are evaluated **once**, when the `def` statement runs, not each time the function is called. The default is stored on the function object. If it is a mutable list, every call that uses the default gets the very same list.

```python
def add(x, bucket=[]):
    bucket.append(x)
    return bucket

add(1)   # [1]
add(2)   # [1, 2]  surprise
```

The second call did not start with an empty list. It reused the one created at definition time, which already held 1. The same trap applies to `{}` and `set()` defaults. It is not a syntax error and nothing is copied per call.

The standard fix is to use `None` as a sentinel and make the real list inside the body, where it is created fresh on every call.

```python
def add(x, bucket=None):
    if bucket is None:
        bucket = []
    bucket.append(x)
    return bucket
```

Use `is None`, not `if not bucket`, so that a caller can still pass in their own empty list and have it used. Immutable defaults such as `0`, `""`, `None` and `()` are safe, since nobody can mutate them.

Closures show a related gotcha: a lambda inside a loop captures the **variable**, not its value at that moment. `[lambda: i for i in range(3)]` gives three functions that all return 2. Bind it with a default, `lambda i=i: i`.

## Identity versus equality

Python has two comparisons that look similar. `==` asks whether two objects have equal **value**; it calls `__eq__`. `is` asks whether two names refer to the very same object, which means their `id()` is equal. So `is` tests identity, `==` tests value equality.

```python
a = [1, 2]
b = [1, 2]
a == b      # True, same contents
a is b      # False, two objects
c = a
c is a      # True, same object
```

You may see `is` seem to work for numbers and strings. CPython caches small ints (about -5 to 256) and interns some strings, so two names can happen to share one object. That is an implementation detail and breaks quickly.

```python
x = 1000
y = 1000
x == y     # True
x is y     # may be False
```

Never use `is` to compare values. Use it for singletons, mainly `None`, `True` and `False`: write `if x is None`. The reason is that `==` can be overloaded by a class to return anything, whereas `is` cannot be, so `is None` is always reliable.

`is` also matters for aliasing checks: after `b = a`, `b is a` is true and mutating one changes the other, while `b = a.copy()` gives `b == a` but `b is not a`.

## Hash tables: dicts and sets

A **dict** is a hash table. To store a key, Python computes `hash(key)`, an integer, reduces it to a slot number in an internal array, and stores the key, value and hash there. To look up, it hashes again, jumps straight to the slot and checks the key matches. No scanning, so lookup, insert and delete are **O(1) on average**.

![hash slots](img/py-hash.png)

Two different keys can land in the same slot. That is a **collision**. Python then probes other slots until it finds a free one or the matching key. With a good hash and a table kept less than about two-thirds full (it resizes as it grows), collisions are short. In the worst case, with many collisions, an operation degrades to O(n). Resizing is amortised like list growth.

A **set** is the same structure with keys only and no values. So `x in my_set` is a hash and a probe: average O(1), against O(n) for a list. Building the set costs O(n) once, so if you test membership more than a few times, convert first.

```python
seen = set()
for x in [3, 1, 3, 2]:
    if x in seen:
        print("dup", x)
    seen.add(x)
```

For a key to work, it must be **hashable**: its hash never changes during its life, and equal objects have equal hashes. In practice that means immutable. If a list could be a key and you appended to it, its hash would change and the dict could never find it again. So the rule: immutable built-ins are hashable, mutable containers are not.

```python
d = {}
d[(1, 2)] = "ok"       # tuple of ints, fine
d[[1, 2]] = "no"       # TypeError: unhashable
d[{1, 2}] = "no"       # set: TypeError
d[{"a": 1}] = "no"     # dict: TypeError
```

A tuple is hashable only if everything inside it is. `([1], 2)` as a key fails. Use a tuple for grid coordinates, `visited.add((r, c))`, and `frozenset` when you need a set as a key.

Ordering: since Python 3.7, a dict **keeps insertion order** as a language guarantee. Iterating gives keys in the order they were first added. It is not sorted by key, and not random hash order. (In 3.6 it was a CPython implementation detail.) Re-assigning an existing key keeps its original position. Sets have no such guarantee.

```python
d = {"b": 1, "a": 2}
d["c"] = 3
list(d)    # ["b", "a", "c"]
```

### Dict and set idioms

These are the patterns you will type constantly. Counting, grouping and lookup all follow from the hash-table cost.

```python
d = {"a": 1}
d["b"] = 2          # insert
d["a"]              # 1, KeyError if missing
d.get("z")          # None, no error
d.get("z", 0)       # 0, default
"a" in d            # True, checks keys
del d["a"]
d.pop("b", None)    # remove, no error
```

Iterate with `.items()` to get key and value together. `.keys()` and `.values()` are views, not copies. Do not add or remove keys while looping over a dict; you get a RuntimeError. Loop over `list(d)` if you need to.

```python
for k, v in d.items():
    print(k, v)
```

The counting pattern with a plain dict uses `get` with a default:

```python
count = {}
for ch in "banana":
    count[ch] = count.get(ch, 0) + 1
# {'b': 1, 'a': 3, 'n': 2}
```

`setdefault(k, default)` returns the value for k, inserting the default first if missing. It is handy for grouping:

```python
groups = {}
for w in ["ab", "cd", "ba"]:
    key = "".join(sorted(w))
    groups.setdefault(key, []).append(w)
```

Sets support maths operations, all cheap: `a | b` union, `a & b` intersection, `a - b` difference, `a ^ b` symmetric difference. `set(lst)` removes duplicates, but does not keep order.

```python
a = {1, 2, 3}
b = {2, 3, 4}
a & b    # {2, 3}
a - b    # {1}
```

Note `{}` is an empty **dict**, not a set. Write `set()` for an empty set.

## The collections module

`collections` has the containers interviews lean on. **`Counter`** is a dict that counts. **`defaultdict`** is a dict that makes missing values for you. **`deque`** is a double-ended queue.

```python
from collections import Counter, defaultdict
c = Counter("banana")
c["a"]            # 3
c["z"]            # 0, no KeyError
c.most_common(1)  # [('a', 3)]

g = defaultdict(list)
g["x"].append(1)  # no setup needed
```

`defaultdict(list)` calls `list()` for any key you read that is missing, then stores it. Great for adjacency lists and grouping. Reading a missing key does create it, which can surprise you when you later count `len(g)`.

The **deque** (say "deck") supports O(1) operations at **both** ends. `append` and `pop` work on the right, `appendleft` and `popleft` on the left.

```python
from collections import deque
q = deque([1, 2, 3])
q.append(4)
q.appendleft(0)
q.popleft()   # 0, O(1)
q.pop()       # 4, O(1)
```

Why can a deque do that when a list cannot? A list is one contiguous array, so removing the first item forces every other item to shift: `list.pop(0)` is O(n). A deque is built as a **doubly linked list of blocks**: each block holds a chunk of items, with links in both directions, and it tracks both ends. Removing from the front just moves a pointer inside the first block. So `deque.popleft()` is O(1), versus O(n) for `list.pop(0)`.

The trade-off is that indexing into the middle of a deque is O(n), since you must walk the blocks. Use it as a queue for BFS, never as a random-access array.

```python
# BFS skeleton
q = deque([start])
seen = {start}
while q:
    node = q.popleft()
    for nb in graph[node]:
        if nb not in seen:
            seen.add(nb)
            q.append(nb)
```

`deque(maxlen=k)` keeps only the last k items, dropping from the other end automatically, useful for sliding windows.

## Heaps with heapq

A **heap** gives fast access to the smallest (or largest) item while allowing quick insertion. Python's `heapq` module does not provide a new type: it works on an ordinary list that it keeps arranged as a binary heap, where each item is no bigger than its two children, so index 0 is always the smallest.

```python
import heapq
h = []
heapq.heappush(h, 5)
heapq.heappush(h, 1)
heapq.heappush(h, 3)
h[0]                  # 1, peek smallest
heapq.heappop(h)      # 1
heapq.heappop(h)      # 3
```

`heapq` is a **min-heap**: `heappop` returns the smallest item. Push and pop are O(log n); peeking at `h[0]` is O(1). The rest of `h` is only partially ordered, so never assume `h[1]` is the second smallest.

Python has no ready-made max-heap. The usual trick is to **push negated values**. The smallest negative number is the largest original, so popping gives the max; negate again when you read it. This works for numbers only, since you cannot negate a string.

```python
h = []
for x in [4, 9, 2]:
    heapq.heappush(h, -x)
-heapq.heappop(h)    # 9
```

There is no `heapq.maxify` and `heappush` has no `reverse=` argument. Recent Python (3.14) added `heapify_max` and related functions, but on older versions negate. For pairs, push tuples: they compare element by element, so `(priority, item)` orders by priority first. Use `(-count, word)` for a max by count.

To turn an existing list into a heap use `heapq.heapify(lst)`. It is **O(n)**, not O(n log n). It works in place from the bottom up: it sifts down each non-leaf node, and the maths works out because most nodes are near the bottom and move only a step or two. The sum of those distances is linear. Calling `heappush` n times costs O(n log n), so heapify is faster when you already have all the data.

```python
nums = [5, 3, 8, 1]
heapq.heapify(nums)    # O(n), in place
nums[0]                # 1
```

`heapq.nlargest(k, it)` and `nsmallest(k, it)` give the top k without a full sort, in about O(n log k). A heap of size k is the standard way to keep the k largest items of a stream.

## Sorting

`sorted(it)` returns a new list; `lst.sort()` sorts in place and returns `None`. Both take `key=` (a function giving the sort value) and `reverse=True`. Both run in O(n log n).

```python
words = ["bb", "a", "ccc"]
sorted(words)                  # ['a', 'bb', 'ccc']
sorted(words, key=len)         # by length
sorted(words, key=len, reverse=True)
```

The sort is **stable**: items that compare equal keep their original relative order. This is guaranteed by the language. CPython uses **Timsort**, a merge sort hybrid that is also fast on data that is already partly ordered. Stability does not depend on the types or on using `key=`.

Stability gives you a trick for sorting by two criteria: sort by the secondary one first, then by the main one, and ties stay in the secondary order. More simply, use a tuple key.

```python
people = [("bo", 30), ("al", 30), ("cy", 25)]
sorted(people, key=lambda p: (p[1], p[0]))
# [('cy', 25), ('al', 30), ('bo', 30)]
```

To sort descending on a number but ascending on a string, negate the number in the tuple: `key=lambda p: (-p[1], p[0])`.

A common mistake is `x = lst.sort()`, which sets x to `None`. Another is mixing types: sorting `[1, "a"]` raises TypeError in Python 3.

## Comprehensions and generators

A **comprehension** builds a collection in one expression. It reads as a loop with the result first.

```python
sq = [x * x for x in range(5)]
ev = [x for x in range(9) if x % 2 == 0]
d = {w: len(w) for w in ["a", "bb"]}
s = {x % 3 for x in range(10)}
```

A **generator** is like a comprehension that produces values lazily. A generator expression uses round brackets. It does nothing until you ask for the next value, and it never holds the full result.

```python
total = sum(x * x for x in range(10**6))
```

That sums a million squares without ever building a million-item list. A generator can be walked only once; after that it is exhausted.

A **generator function** is an ordinary `def` that uses the keyword **`yield`**. Calling it does not run the body; it returns a generator object. Each time you ask for a value, the body runs until the next `yield`, hands that value out, and **pauses** with its local variables kept. The next request resumes right after the yield. `return` would end the function for good.

```python
def count_up(n):
    i = 0
    while i < n:
        yield i
        i += 1

for v in count_up(3):
    print(v)     # 0 1 2
```

So why use a generator over a list? Because it is **lazy**: values are made one at a time on demand, so memory stays low, even for huge or endless sequences (reading a big file line by line, an infinite counter). What you give up: no `len()`, no indexing, no sorting, and no second pass. Generators are not made thread-safe just by being generators.

`next(gen)` gives the next value, raising `StopIteration` when done. `any(...)` and `all(...)` with a generator stop as soon as the answer is known, which is a nice speed win.

## Integers and numbers

Python's `int` has **arbitrary precision**. It grows as needed, limited only by memory, so there is no overflow and no wrap-around. `2**100` is just a number. This differs from Java and C, where a 32-bit `int` silently wraps past 2^31 - 1 and a 64-bit `long` wraps past 2^63 - 1.

```python
2 ** 100      # 1267650600228229401496703205376
2 ** 63 + 1   # fine, no OverflowError
```

Interview problems that say "return the result mod 10^9 + 7" exist to protect fixed-width languages. In Python you can often compute the exact value and take `%` at the end, though doing the mod as you go keeps numbers small and fast. Huge ints get slower: multiplying big numbers is not O(1).

If you want to simulate 32-bit overflow in a problem, you must do it yourself, for example with `x & 0xFFFFFFFF`.

Other number facts worth knowing:

- `/` is always true division and returns a float. `//` is floor division, and it rounds toward negative infinity: `-7 // 2` is `-4`.
- `%` takes the sign of the divisor: `-7 % 3` is `2`. That makes `i % n` safe for wrapping indices.
- `float` is 64-bit and imprecise: `0.1 + 0.2 == 0.3` is `False`. Use `math.isclose`.
- `float("inf")` is a handy initial value for a minimum search.
- `divmod(a, b)` gives quotient and remainder together.

```python
-7 // 2          # -4
-7 % 3           # 2
7 / 2            # 3.5
best = float("inf")
```

## Threads, the GIL and processes

The standard CPython interpreter has a **Global Interpreter Lock**, the **GIL**. It is a mutex that lets only one thread execute Python bytecode at a time, even on a machine with many cores. It exists to keep CPython's memory management (reference counting) simple and safe.

Consequence: threads do not make **CPU-bound** code faster. If you start four threads doing arithmetic, they take turns on one core. Threads do help with **I/O-bound** work (network, disk, waiting) because a thread releases the GIL while it waits, letting another run.

```python
from threading import Thread
# fine for downloads, useless for maths
ts = [Thread(target=work) for _ in range(4)]
```

To speed up CPU-bound code on the classic CPython build, use **multiprocessing**. Each process is a separate interpreter with its own memory and its own GIL, so processes run truly in parallel on different cores. The costs are start-up time and that data must be sent between processes (pickled) rather than shared.

```python
from multiprocessing import Pool
with Pool(4) as p:
    p.map(heavy, [1, 2, 3, 4])
```

More threads, a larger thread pool, and `asyncio` all stay under one GIL. `asyncio` is single-threaded cooperative multitasking: great for many waiting connections, no help for CPU-heavy work.

Free-threaded builds of CPython, which remove the GIL, are officially supported from 3.14 but are not the default. So the usual answer remains: threads for I/O, processes for CPU.

The GIL does not make your code thread-safe. It protects the interpreter, but a sequence like `x += 1` is several bytecodes, and another thread can run between them, so you still need a `Lock` for shared counters.

## Quick reference

Costs to know cold, then the traps.

| Operation | Cost |
|---|---|
| list append | O(1) amortised |
| list insert or pop at front | O(n) |
| `x in list` | O(n) |
| `x in set` or dict key | O(1) average |
| `deque.popleft()` | O(1) |
| `heappush`, `heappop` | O(log n) |
| `heapify` | O(n) |
| `sorted`, `sort` | O(n log n) |
| slice or `[::-1]` | O(n) copy |

- Dict keys must be hashable, so immutable: tuples of ints yes; lists, sets and dicts no.
- `b = a` shares one object; use `a.copy()` for a separate list.
- Never use a mutable default argument; use `None` and build it inside.
- `is` compares identity, `==` compares value.
- Dicts keep insertion order (3.7 onward); `sorted` is stable.
- `heapq` is a min-heap: negate for a max-heap.
- Generators use `yield` and are lazy; they save memory, not time.
- The GIL means one thread runs bytecode at a time: use `multiprocessing` for CPU work.
- Python ints never overflow.
