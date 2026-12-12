# Time and Space Complexity

**Complexity analysis** answers one question: as the input gets bigger, how fast does the cost grow? Nobody cares that a loop took 3 ms on your laptop. They care that doubling the input makes it twice as slow, or four times as slow, or a million times as slow. This note builds every standard result from scratch by counting, so that you can re-derive an answer in an interview instead of remembering it. The method is always the same: count how many times the innermost line runs, as a function of n, then keep only the part that grows fastest.

## What Big-O Counts

We measure cost in **basic steps**, not seconds. A basic step is one operation that takes a fixed amount of time: an addition, a comparison, an array read, an assignment. We then write the number of steps as a function of the input size n, such as $T(n) = 3n + 5$. This lets us compare algorithms without caring about the machine.

**Big-O** describes how T(n) behaves for large n. Saying T(n) is O(f(n)) means that past some point, T(n) is never more than a fixed multiple of f(n). It is an **upper bound on growth**. For $T(n) = 3n + 5$ we pick the multiple 4: once n is at least 5, 3n + 5 is at most 4n. So T(n) is O(n).

Why bother with growth instead of exact counts? Because for large inputs the growth rate beats everything else. A slow computer running an O(n) algorithm will eventually beat a fast computer running an O(n^2) algorithm, once n is big enough. Machine speed changes the constant, but only the algorithm changes the **growth rate**.

The usual cost measured is the **worst case**, the most steps any input of size n can force. Sometimes we state the **average case** instead (for example hash map inserts). Always say which one you mean.

## Dropping Constants and Small Terms

Two rules turn a messy step count into a clean class.

The first rule: **drop constant factors**. If T(n) = 2n, then 2n is at most 2 times n, so it is O(n). A loop that does two things per iteration is still linear. So O(2n) is the same class as O(n), and so is O(100n). The real runtime differs by the factor, but the growth rate is the same: double n and either one doubles.

The second rule: **keep the dominant term in a sum**. Take n + n^2. For n = 10 that is 10 + 100. For n = 1000 it is 1000 + 1000000. The n part is a rounding error. In general, n is at most n^2 (when n is at least 1), so n + n^2 is at most 2n^2, which is O(n^2). So O(n + n^2) simplifies to **O(n^2)**, and that is also the tight bound, since n^2 alone already grows at that rate.

```text
5n^3 + 40n^2 + 7n + 900
  drop lower terms   ->  5n^3
  drop the constant  ->  n^3
answer: O(n^3)
```

The number of nested loops sets the exponent: three nested loops over n give n^3, and a constant multiplier never moves into the exponent.

There is one trap. Dropping constants only works when the constant really is fixed. An inner loop that runs 5 times is a constant. An inner loop that runs n times is not. Always ask whether a loop bound depends on the input.

Two more small facts. Sums of different variables keep both: O(m + n) stays as it is, because m and n are independent and either can dominate. And a product of costs multiplies: n steps each costing log n steps gives n log n.

## Single and Sequential Loops

The simplest case is a loop that runs a fixed amount of work per item.

```python
for i in range(n):
    total += a[i]      # O(1) work
```

The body runs n times at constant cost each, so the total is n times a constant: **O(n)**. The start value does not matter. `for i in range(5, n)` runs n - 5 times, still O(n). What counts is how many times the body runs.

Now put two loops one after the other.

```python
for i in range(n):
    f(i)
for j in range(n):
    g(j)
```

The costs **add**: n + n = 2n, and dropping the constant gives O(n). Sequential blocks add, nested blocks multiply. This is the most useful single rule. If the second loop were over m items instead, the answer would be O(n + m).

Constant inner loops fall out of the same rule. An outer loop of n with an inner loop of exactly 5 iterations does 5n steps, which is **O(n)**. The 5 is a constant factor and is dropped, exactly as in the previous section.

Another common shape: an operation that merges two sorted arrays of sizes m and n using two pointers. Each step compares the two front elements and advances exactly one pointer, so every element is passed once and never revisited. Total steps are at most m + n, so the merge is **O(m + n)**. It is not m times n, because we never compare every pair.

## Halving Loops and Logarithms

Now a loop whose counter does not step by one.

```python
i = 1
while i < n:
    i *= 2
```

Track i: 1, 2, 4, 8, 16, ... After k iterations, i equals 2^k. The loop stops when 2^k reaches n. Solving 2^k = n for k means asking "what power of 2 gives n?", and that is the definition of a **logarithm**: $k = \log_2 n$. So the loop runs about log2 n times and costs **O(log n)**.

Read $\log_2 n$ as "how many times can I double 1 before reaching n" or equivalently "how many times can I halve n before reaching 1". For n = 16: 16, 8, 4, 2, 1 is four halvings, and log2 16 = 4. For n = 1,000,000 it is only about 20. This is why log n is almost as good as constant time: a million items need 20 steps and a billion need 30.

![halving 16 down to 1 takes log2 16 = 4 steps](img/cx-halving.png)

The loop `while (n > 0) n /= 2;` is the same thing running backwards. Integer division halves n each time, so after k steps it is about n / 2^k, which becomes 0 when 2^k exceeds n. That is about log2 n steps, **O(log n)**. It is the shape of **binary search**: each comparison throws away half of the remaining range.

The base of the logarithm does not matter in Big-O. Changing base multiplies by a constant: $\log_2 n = \log_{10} n \times \log_2 10$, and the constant is dropped. A loop that multiplies by 3 each time is also O(log n).

Combine this with nesting. If the outer loop runs n times and each pass runs a doubling inner loop (`j *= 2` while j < n), the inner loop costs log n each time. Nested costs multiply, so the total is **O(n log n)**.

A similar loop to watch for is a loop that adds instead of multiplying. `for (i = 1; i < n; i += 2)` runs about n/2 times, which is O(n). Adding a constant is linear. Only multiplying or dividing gives a log.

Finally, a bit trick that looks like it should be log n but depends on the data. The loop `while (n) { n &= n - 1; count++; }` counts set bits. Subtracting 1 flips the lowest set bit to 0 and turns every bit below it into 1. AND-ing with the original therefore clears exactly the lowest set bit and nothing else.

```text
n     = 10100   (two set bits)
n - 1 = 10011
n&n-1 = 10000   one bit cleared
n     = 10000
n - 1 = 01111
n&n-1 = 00000   done, 2 iterations
```

So the loop runs once per set bit: cost **O(number of set bits)**. In the worst case, all bits are set and that is log2 n bits, but it is often far fewer.

## Nested Loops and Triangles

When loops are nested, count the total number of times the innermost body runs. If the inner loop always runs the same number of times, multiply.

```python
for i in range(n):
    for j in range(n):
        work()
```

The inner loop runs n times for each of n outer iterations: n x n = **O(n^2)**. Three nested loops multiply to n x n x n = **O(n^3)**. The classic cubic example is naive matrix multiplication: the result has n^2 cells, and each cell is a dot product of n multiply-adds, so n^2 x n = O(n^3).

Now the case where the inner bound depends on the outer variable.

```python
for i in range(n):
    for j in range(i):
        work()
```

When i = 0 the inner loop runs 0 times, when i = 1 once, when i = 2 twice, and so on up to n - 1. So the total is a sum.

```text
0 + 1 + 2 + ... + (n-1)
```

To add this, pair the first term with the last. 0 + (n-1) = n-1, then 1 + (n-2) = n-1, then 2 + (n-3) = n-1. Every pair sums to n - 1, and there are n/2 pairs. So the total is $\frac{n(n-1)}{2}$. Expanding gives n^2/2 - n/2, whose dominant term is n^2/2. Drop the constant 1/2 and you get **O(n^2)**.

![the pairs i<j fill half of an n by n grid](img/cx-triangle.png)

A picture also shows it. Draw an n by n grid with one cell for each pair (i, j). The loop visits only the cells where j < i, which is the lower triangle: roughly half the grid. Half of n^2 is still quadratic. A triangle is not n log n and it is not n. The constant 1/2 is simply dropped.

The same count answers "check for duplicates by comparing every pair". There are n(n-1)/2 pairs, so pairwise comparison is **O(n^2)**. It also answers the cost of calling `list.add(0, x)` on an ArrayList n times. Inserting at the front shifts every current element right. The first insert shifts 0, the second 1, the third 2, and so on, giving 0 + 1 + ... + (n-1) = **O(n^2)** total.

A string built with `s += c` in a loop in Java behaves the same way. Strings are immutable, so each `+=` creates a new string and copies every character so far. After the first char there is 1 to copy, then 2, then 3, up to n. Again 1 + 2 + ... + n, which is n(n+1)/2 = **O(n^2)**. Using a `StringBuilder` appends into a growable buffer instead, and the whole build is O(n).

## Square Roots and Harmonic Sums

Two loops need slightly different counting.

```python
i = 1
while i * i <= n:
    i += 1
```

The loop stops once i squared exceeds n, that is, once i is bigger than the square root of n. i goes up by one each time, so it runs about $\sqrt{n}$ times: **O(sqrt n)**. This is the loop that checks whether a number is prime by trying divisors up to its square root. For comparison, sqrt n sits between log n and n: for n = 1,000,000, log2 n is 20, sqrt n is 1000 and n is 1,000,000.

The second loop is a sum that does not collapse as neatly.

```python
for i in range(1, n + 1):
    for j in range(i, n + 1, i):   # j = i, 2i, 3i, ...
        work()
```

For a given i, j steps by i, so it takes about n/i steps to get from i up to n. For i = 1 that is n steps, for i = 2 it is n/2, for i = 3 it is n/3, and so on. The total is

```text
n/1 + n/2 + n/3 + ... + n/n  =  n * (1 + 1/2 + 1/3 + ... + 1/n)
```

The bracket is the **harmonic series**. It grows very slowly: it is about the natural log of n. You can see why by grouping terms. Terms from 1/2 to 1/3 are two terms each at least 1/4, so they add up to at least 1/2. Terms 1/4 to 1/7 are four terms each at least 1/8, so at least 1/2 again. Every doubling of the range adds about 1/2, and there are log2 n doublings. So the bracket is about log n, and the total is **O(n log n)**.

This is exactly the **sieve of Eratosthenes** pattern: for each i, cross out its multiples. The sieve is much faster than n^2 because most values of i contribute very little.

## Recursion Trees

A recursive algorithm's cost is described by a **recurrence**, a formula for T(n) in terms of smaller T. To solve it, draw the **recursion tree**: each node is one call, children are the calls it makes, and next to each node you write the work that call does by itself (not counting its children). The total is the sum of work over all nodes, which you add up level by level.

### One call per level

Take f(n) = f(n-1) + O(1). Each call does constant work and makes one call on a problem one smaller. The tree is a single chain: n, n-1, n-2, ..., 1. That is n nodes, each doing 1 unit, so the total is n: **O(n)**. The depth is also n, which matters for stack space later.

### Two calls on a problem one smaller

Take f(n) = 2 f(n-1) + O(1). This is the shape of the naive recursive Fibonacci, `fib(n) = fib(n-1) + fib(n-2)`, which is a little better than doubling but close.

```text
level 0:  1 call          (size n)
level 1:  2 calls         (size n-1)
level 2:  4 calls         (size n-2)
level k:  2^k calls       (size n-k)
...
level n:  2^n calls       (size 0)
```

Total calls: 1 + 2 + 4 + ... + 2^n = 2^(n+1) - 1, which is **O(2^n)**. The sum of a doubling series is always about twice its last term, which is a fact worth remembering. For naive Fibonacci the two children have sizes n-1 and n-2, so the tree is lopsided and shallower on one side. The exact count is about 1.618^n, but 2^n is the accepted upper bound and you say "exponential".

The reason this is so wasteful is that the same subproblems are solved over and over (fib(n-2) is computed once from fib(n) and again from fib(n-1)). Caching results, **memoisation**, collapses the tree to n distinct calls.

### Halving

Binary search: each call does constant work and recurses on half the range, T(n) = T(n/2) + O(1). The tree is a chain again, but the sizes go n, n/2, n/4, ..., 1. The chain is log2 n nodes long, each costing 1, so the total is **O(log n)**.

### Merge sort

Merge sort splits the array into two halves, sorts each recursively, then merges in linear time: T(n) = 2T(n/2) + O(n). Draw the tree and write the merge work beside each node.

![merge sort tree with n of work on every level](img/cx-tree.png)

- Level 0 has one node of size n, with merge work n.
- Level 1 has two nodes of size n/2, each doing n/2, so n in total.
- Level 2 has four nodes of size n/4, each doing n/4, so n in total.
- Level k has 2^k nodes of size n/2^k, so the level total is 2^k x n/2^k = n.

Every level costs exactly n, because the pieces are smaller but there are proportionally more of them. The number of levels is how many halvings it takes to reach size 1, which is log2 n (and one extra level of leaves). So the total is n per level times log n levels: **O(n log n)**.

The picture to hold is this: **work per level** times **number of levels**. Whenever work per level is stable, you only need the depth.

### Divide and conquer with trivial work

Now T(n) = 2T(n/2) + O(1), the same splitting but with constant work per call (for example finding the maximum of an array by splitting). The levels have 1, 2, 4, ... calls, each doing 1 unit. The bottom level has 2^(log2 n) = n nodes, and the level totals form a doubling series 1 + 2 + 4 + ... + n, which is about 2n. So the total is **O(n)**. Here the leaves dominate, and the bottom level alone already costs n.

## The Master Theorem

The last two examples show two different outcomes from the same tree shape, depending on the work per call. The **master theorem** packages the three possible outcomes. It handles recurrences of the form

```text
T(n) = a * T(n/b) + O(n^d)
```

where a is the number of recursive calls, b is how much the size shrinks, and n^d is the work done outside the calls. Build the tree. Level k has a^k nodes, each of size n/b^k, each doing (n/b^k)^d work. So level k costs

```text
a^k * (n / b^k)^d  =  n^d * (a / b^d)^k
```

That is a geometric series in the ratio $r = a / b^d$. The depth is log_b n levels. The answer depends on whether r is more than 1, exactly 1 or less than 1, which is the same as comparing a with b^d.

- **Case 1, a > b^d (leaves dominate):** r > 1, so each level costs more than the one above and the bottom level wins. The number of leaves is a^(log_b n) = n^(log_b a), so $T(n) = O(n^{\log_b a})$. Intuition: the branching is so fast that the work multiplies faster than the problem shrinks.
- **Case 2, a = b^d (levels balanced):** r = 1, every level costs the same n^d, and there are log n levels, so $T(n) = O(n^d \log n)$. Intuition: splitting and shrinking cancel out exactly.
- **Case 3, a < b^d (root dominates):** r < 1, the costs shrink geometrically going down, so the top level dominates and $T(n) = O(n^d)$. Intuition: the problem shrinks faster than the branching multiplies it, so almost all the work is in the first merge or split.

Check against the examples. Merge sort has a = 2, b = 2, d = 1, so b^d = 2 equals a, which is case 2: n log n. The constant-work split has a = 2, b = 2, d = 0, so b^d = 1 is less than a = 2, which is case 1: n^(log2 2) = n^1 = **O(n)**. Binary search has a = 1, b = 2, d = 0, so b^d = 1 equals a, case 2: n^0 log n = **log n**. A recurrence like T(n) = T(n/2) + n has a = 1, b^d = 2, case 3: O(n), because n + n/2 + n/4 + ... is a series that adds up to 2n.

The master theorem only applies to the divide-and-conquer shape (shrinks by division). A recurrence like f(n) = 2f(n-1) + 1 subtracts instead, so use the tree directly, as in the previous section.

## Amortised Analysis

Some operations are usually cheap and occasionally expensive. **Amortised analysis** spreads the occasional cost across all the operations to give the average cost per operation over a worst-case sequence. It is not a probabilistic average. It is a guarantee about any sequence of n operations.

The standard example is **dynamic array append** (Python list, Java ArrayList). The array has a capacity. If there is a free slot, `append` writes there in O(1). If the array is full, it allocates a new array of **double** the capacity, copies every element across, and then appends. One copy of a big array costs O(n), so a single append can be O(n). Yet appends are **amortised O(1)**.

Start with capacity 1 and append n items. A resize happens when the size reaches 1, 2, 4, 8, ... and each resize copies that many elements.

![array doubling copies 1, 2, 4, 8 elements](img/cx-doubling.png)

```text
total copy work = 1 + 2 + 4 + 8 + ... + n/2
                < n
```

A doubling series sums to less than its next term: 1 + 2 + 4 + 8 = 15, which is less than 16. So all copying across n appends costs less than n. Add the n plain writes, and the grand total is less than 2n, or O(n) for n appends. Divide by n appends: **O(1) per append on average**.

Why doubling and not "grow by 10 slots"? With a fixed increase of c, resizes happen every c appends, and each copies everything so far: c + 2c + 3c + ... gives O(n^2/c) total, which is O(n^2) for constant c. The geometric growth is what makes the sum collapse. Growing by a factor of 1.5 also works, with a different constant.

Another way to see it is the **accounting method**. Charge each append 3 coins. One pays for the write itself. The other two are saved. When a resize copies m elements, the m/2 elements added since the last resize have saved m coins, enough to pay for the copies. Nothing ever goes into debt, so 3 coins per append is a valid constant bound.

Amortised is not the same as average case. It makes no assumption about the input, and it holds for every sequence of operations. Individual operations can still be slow, which matters in real-time code.

## Costs of Common Operations

A lot of interview complexity questions reduce to knowing the per-operation cost, then multiplying by the number of operations.

- **HashMap insert (average): O(1).** A hash function turns the key into a bucket index, so an insert goes straight to the bucket. n inserts cost n x O(1) = **O(n)**. Nothing is compared or sorted. Occasional resizes are amortised exactly like array doubling.
- **TreeMap insert: O(log n).** A TreeMap is a balanced (red-black) search tree. Inserting walks from the root to a leaf, and a balanced tree has height about log2 n, so each insert is O(log n) and n inserts cost **O(n log n)**. You pay this for keeping keys in order.
- **Binary search: O(log n)**, so n separate searches on a sorted array of n elements cost n x log n = **O(n log n)**.
- **Sort then scan:** sorting costs n log n, and the scan costs n. Sequential costs add, giving n log n + n, and the dominant term wins: **O(n log n)**.
- **Duplicates with a HashSet:** one pass, each membership test and insert is O(1) on average, so **O(n) time**. The set may end up holding all n items, so **O(n) space**. The alternative of sorting in place and then checking neighbours uses O(n log n) time and only O(1) extra space. It is a time-space trade.
- **Sorting n strings of length L:** a comparison sort does about n log n comparisons, but comparing two strings can take up to L character checks. So the cost is **O(L n log n)**. Forgetting L is a classic mistake.
- **DFS on an r by c grid:** each cell is visited at most once (you mark it), and from each cell you look at a constant number of neighbours (4 or 8). So the cost is proportional to the number of cells: **O(r x c)**.

### Heaps: heapify versus repeated push

A **binary heap** is a tree in which each parent is smaller than its children (for a min-heap). Pushing a new item adds it at the bottom and **sifts up** along one path, which is at most the tree height, about log2 n. So pushing n items one by one costs at most n x log n: **O(n log n)**.

**Heapify** builds a heap from an array of n items at once, working from the bottom up and **sifting down** each node. A sift down costs at most the height of that node's subtree, not of the whole tree. In a tree with n nodes, about n/2 nodes are leaves (height 0, no work), n/4 have height 1, n/8 have height 2, and so on. So the total work is

```text
sum over h of (n / 2^(h+1)) * h  =  n * (1/2 + 2/4 + 3/8 + 4/16 + ...)
```

The bracket is a series that adds up to 2 (the terms k/2^k shrink fast enough that the sum settles at 2 and never grows with n). So the total is at most about 2n, which is **O(n)**. The intuition: most nodes are near the bottom, and they have almost nowhere to sift. Push-by-push is worse because each new item may need to climb the entire height, and half the items are inserted at the deepest level where the climb is longest.

## Subsets and Permutations

Some problems have an answer that is itself exponentially big. The cost of listing the answer is at least its size.

A set of n elements has 2^n **subsets**: each element is independently in or out, so 2 choices n times gives 2 x 2 x ... x 2 = 2^n. Writing out a subset takes up to n steps (it can hold n elements), so listing every subset costs **O(n x 2^n)**. If a problem only asks you to count the subsets, or the cost is per subset, 2^n is the key factor.

The number of **permutations** (orderings) of n items is n! = n x (n-1) x ... x 1. There are n choices for the first position, then n-1 for the second, and so on. Each permutation has n items to output or copy, so generating all of them costs **O(n x n!)**.

How fast is n! compared with 2^n? n! has n factors and from the third onwards each one is at least 3. So it is much larger than 2^n.

```text
n      2^n        n!
5      32         120
10     1,024      3,628,800
20     1,048,576  2.4 * 10^18
```

This is why brute-force over all orderings (travelling salesman by trying every route) stops working around n = 11 to 12, and brute-force over all subsets stops around n = 25 to 30.

## Growth Rates Compared

You need to rank growth rates quickly. From slowest to fastest:

```text
1  <  log n  <  sqrt n  <  n  <  n log n  <  n^2  <  n^3  <  2^n  <  n!
```

Three principles let you place anything.

1. **Powers of n: compare exponents.** sqrt n is n^0.5, and n x sqrt n is n^1.5. Since 2 > 1.5 > 1, n^2 beats n^1.5, which beats n. So n^2 is asymptotically larger than n log n, n and n^1.5.
2. **Logs are weaker than any power.** log n grows more slowly than n^0.001 does eventually. So n log n sits just above n (it is n times a very small extra factor) and well below n^2, since n log n vs n^2 comes down to log n vs n.
3. **Exponentials beat every polynomial, and factorials beat exponentials.** 2^n multiplies by 2 each time n goes up by one, whereas n^3 only multiplies by (n+1)^3/n^3, which tends to 1. And n! multiplies by n+1, which eventually exceeds 2 by any amount.

![growth curves for n, n log n, n^2 and 2^n](img/cx-growth.png)

The curves show it: 2^n starts below n^2 at small n but crosses it and shoots off the chart. That is why Big-O talks about large n. For n = 3 the exponential 2^n = 8 is less than n^2 = 9 and nobody would notice. As a rule of thumb for a one-second limit of roughly 10^8 simple steps: n = 10^5 to 10^6 needs O(n log n) or better, n = 10^4 allows O(n^2), n = 500 allows O(n^3), n = 25 allows O(2^n), and n = 11 allows O(n!).

## Why Sorting Needs n log n

Merge sort and heap sort are O(n log n). Can any **comparison sort** do better? No, and the argument is a counting one, with no need to examine particular algorithms.

A comparison sort learns about the input only by asking questions of the form "is a less than b?", each with a yes/no answer. Draw every possible run of the algorithm as a **decision tree**. Each internal node is one comparison, each branch is its answer, and each leaf is a final conclusion: a specific ordering of the input.

![decision tree for sorting three items](img/cx-decision.png)

Now count. With n distinct items there are n! possible orderings, and the algorithm must be able to output each one (the correct answer for different inputs is different). So the tree needs at least n! leaves. A binary tree of height h has at most 2^h leaves. Therefore

```text
2^h >= n!      so      h >= log2(n!)
```

The height h is the number of comparisons on the longest path, which is the **worst-case** number of comparisons. So any comparison sort needs at least log2(n!) comparisons in the worst case. How big is that?

Use a simple bound: n! has n factors, and its largest n/2 of them are each at least n/2. So n! >= (n/2)^(n/2). Taking logs,

```text
log2(n!) >= (n/2) * log2(n/2) = (n/2)(log2 n - 1)
```

The right side is about (n/2) log2 n, which grows like n log n. (An upper bound of n! <= n^n gives log2(n!) <= n log2 n, so it is exactly of order n log n.) So log2(n!) is **Theta(n log n)**, and every comparison sort needs **Omega(n log n)** comparisons. Merge sort is therefore asymptotically optimal among comparison sorts.

The escape hatch is to not compare. Counting sort and radix sort read the keys' digits directly and can run in O(n) for bounded integer keys. The lower bound applies only to algorithms that learn by comparing whole items.

## Space and the Call Stack

**Space complexity** counts the extra memory an algorithm uses as n grows, measured with the same Big-O rules. We usually count extra space beyond the input, though some questions include the input. State which one you mean.

- **A matrix of n by n values** stores n x n = **O(n^2)** numbers. Rows times columns.
- **Iterative Fibonacci** with two variables, `a, b = b, a + b`, remembers only the last two values at any moment. The memory does not grow with n, so it is **O(1)** space. A version that stores all values in a list, or a memoised recursion, needs O(n).
- **A HashSet** for duplicate checking holds up to n items, so O(n).

The less obvious cost is the **call stack**. Each active function call occupies a **stack frame** holding its local variables and return address. Only the calls currently in progress are on the stack, which means the stack's size is the **maximum recursion depth** times the frame size, not the total number of calls ever made.

Take recursive DFS on a binary tree. When it descends into a child, the parent's frame stays on the stack, waiting. When it returns, that frame leaves. The deepest the stack can get is the length of the longest root-to-leaf path, which is the tree's **height**.

- **Path-shaped (degenerate) tree** of n nodes: every node has one child, so the height is n. The stack grows to n frames: **O(n)** space. This is the worst case for recursion depth.
- **Balanced binary tree**: each level doubles the node count, so n nodes need only log2 n levels. The height is about log2 n, so the stack holds **O(log n)** frames. It is not n: the stack does not store every node, just the current path.

The same logic gives the earlier recursion costs. f(n) = f(n-1) + O(1) goes n deep, so it needs O(n) stack even though it keeps no data. Recursive binary search halves its range each call, so its depth is log2 n and it uses **O(log n)** stack (an iterative version needs only O(1)). Naive Fibonacci takes O(2^n) time, but its depth is only n, since a branch is finished before the next one starts, so its stack is O(n). Merge sort uses O(log n) stack but O(n) for its merge buffer, so O(n) in total.

Remember that the stack counts as space even when you never declared a data structure. "I used no extra arrays" is not the same as "O(1) space" if the recursion is deep.
