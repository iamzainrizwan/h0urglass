# Algorithms for Interviews

An **algorithm** is a step-by-step recipe for solving a problem, and interviews judge it by two things: is it correct, and how does its cost grow as the input grows. This note builds up from sorting and searching, through graphs, to dynamic programming, greedy methods and the patterns (two pointers, sliding window, backtracking) that online assessments keep reusing. For each one you get the intuition, a trace on a tiny input, when to reach for it, and short Python. Costs are written in **Big-O**: n is the input size, V the number of vertices of a graph and E the number of edges.

## Big-O, recurrences and amortising

**Big-O** describes how the work grows when the input gets large, ignoring constants. O(1) is constant, O(log n) grows very slowly (doubling n adds one step), O(n) grows in step, O(n log n) is slightly worse, O(n^2) is a loop inside a loop, O(2^n) doubles with each extra item and O(n!) is every ordering. Worst case means the nastiest input of size n, average case means a typical input, and best case means the friendliest input.

Divide and conquer algorithms are analysed with a **recurrence**: an equation for the cost T(n) in terms of smaller copies of itself. The shape is T(n) = a * T(n/b) + f(n): split into a pieces of size n/b, then do f(n) extra work to split and combine. Draw the recursion tree. Each level does some total work, and you add up the levels.

Take T(n) = 2T(n/2) + O(n). Two halves, plus a linear merge. Level 0 does n work. Level 1 has two problems of size n/2, so n work in total. Level 2 has four problems of size n/4, so again n. The sizes halve each level, so there are log2 n levels, each doing about n work. The total is **O(n log n)**. This is the merge sort recurrence, and the **master theorem** calls it the balanced case, where every level costs the same.

Now T(n) = T(n/2) + O(1). One half, constant work to choose it. The problem shrinks n, n/2, n/4, ... down to 1, which takes log2 n steps of O(1) each. The total is **O(log n)**. This is binary search.

The other two shapes are worth knowing. If the work is dominated by the top level (T(n) = T(n/2) + O(n)), the total is a geometric series n + n/2 + n/4 + ... which is O(n), and that is quickselect. If the leaves dominate (T(n) = 2T(n/2) + O(1)), you end up touching every element once, which is O(n).

**Amortised cost** is the average cost per operation over a worst-case sequence of operations. It is not an average over random inputs, and it is not the cost of the single slowest operation. The standard example is appending to a dynamic array. Most appends cost O(1). Occasionally the array is full, and doubling it costs O(n) to copy. But after a doubling there are n free slots, so n cheap appends follow before the next copy. Over any sequence of n appends the total is about 3n, so each append is **amortised O(1)** even though one append can be O(n). The guarantee holds for the worst sequence, which is what separates it from a probabilistic claim.

## The simple sorts

Sorting means rearranging items into order. A **comparison sort** only learns about the data by asking whether one item is less than another. The three simple ones all take O(n^2) in the worst case, and they are worth knowing because they are short and because one of them is useful.

**Bubble sort** repeatedly walks the array comparing adjacent pairs and swapping any that are out of order. Each pass floats the largest remaining item to the end, like a bubble rising. In the worst case, a reversed array, every pair needs a swap, which is n(n-1)/2 swaps, so the **worst case is O(n^2)**. If you stop early when a whole pass makes no swaps, a sorted array takes one pass, so the best case is O(n).

```python
def bubble(a):
    n = len(a)
    for end in range(n - 1, 0, -1):
        swapped = False
        for i in range(end):
            if a[i] > a[i + 1]:
                a[i], a[i+1] = a[i+1], a[i]
                swapped = True
        if not swapped:
            return
```

**Selection sort** finds the smallest item in the unsorted part and swaps it to the front, then repeats. It always scans the whole remainder, so it is O(n^2) even on sorted input. Its long-distance swaps also make it unstable (more on stability later).

**Insertion sort** works like sorting a hand of playing cards. Keep a sorted prefix. Take the next item and slide it left past every larger item until it fits. Trace on [3, 1, 2]: the prefix is [3]; take 1, it is smaller than 3, so shift 3 right and drop 1 in front, giving [1, 3]; take 2, shift 3 right, 2 is bigger than 1 so it stops, giving [1, 2, 3].

```python
def insertion(a):
    for i in range(1, len(a)):
        x = a[i]
        j = i - 1
        while j >= 0 and a[j] > x:
            a[j + 1] = a[j]
            j -= 1
        a[j + 1] = x
```

The inner loop runs once for each pair that is in the wrong order, called an **inversion**. So the total cost is about n plus the number of inversions. On an already sorted array there are no inversions: each element is compared once with its predecessor and not moved, n - 1 comparisons, so the **best case is O(n)**. On a reversed array there are n(n-1)/2 inversions, so O(n^2).

That is why insertion sort is the **best simple sort for a nearly sorted array**: few inversions means close to O(n). Selection sort ignores the existing order, and heap sort rebuilds a heap regardless. Real libraries exploit this: TimSort uses insertion sort on small runs, where the constant factor is tiny and the data is often almost ordered.

## Merge sort

**Merge sort** is divide and conquer. Split the array in half, sort each half by recursion, then **merge** the two sorted halves. Merging is the easy part: keep one pointer at the front of each half, repeatedly copy the smaller front item to the output and advance that pointer. It takes one pass, so merging n items costs O(n).

![merge sort splits then merges](img/alg-mergetree.png)

Trace [5, 2, 4, 1]. Split into [5, 2] and [4, 1], then into single items, which are sorted by definition. Merge [5] and [2]: 2 is smaller, then 5, giving [2, 5]. Merge [4] and [1] to get [1, 4]. Merge [2, 5] with [1, 4]: 1, then 2, then 4, then 5, giving [1, 2, 4, 5].

```python
def merge_sort(a):
    if len(a) <= 1:
        return a
    mid = len(a) // 2
    left = merge_sort(a[:mid])
    right = merge_sort(a[mid:])
    out, i, j = [], 0, 0
    while i < len(left) and j < len(right):
        if left[i] <= right[j]:
            out.append(left[i]); i += 1
        else:
            out.append(right[j]); j += 1
    return out + left[i:] + right[j:]
```

The **worst-case time is O(n log n)**. The array is halved every time, giving log n levels, and each level merges n items in total. Crucially this does not depend on the input order, so the best, average and worst cases are all O(n log n). That predictability is merge sort's selling point against quicksort.

The price is **extra space of O(n) on arrays**. Merging needs a temporary buffer to write into, because merging in place would overwrite items not yet read. On linked lists you can merge by relinking nodes, so no buffer is needed there.

Merge sort is **stable**: equal items keep their original relative order. The `<=` in the code is the reason. On a tie it takes from the left run first, and the left run holds the items that were earlier in the input.

## Quicksort

**Quicksort** also divides and conquers, but it does the hard work before recursing. Pick a **pivot**, then **partition**: rearrange the array so everything smaller than the pivot is on its left and everything larger is on its right. The pivot is now in its final sorted position. Recurse on the two sides. There is no merge step, because the pieces are already in the right places.

![partition around pivot 3](img/alg-partition.png)

The Lomuto partition below uses the last item as pivot and a boundary `i` that marks the end of the "small" zone. Trace [5, 2, 9, 1, 7, 3] with pivot 3. Scan left to right. 5 is bigger, skip. 2 is small, swap it to the boundary: [2, 5, 9, 1, 7, 3]. 9 is bigger. 1 is small, swap with the first big item: [2, 1, 9, 5, 7, 3]. 7 is bigger. Finally swap the pivot into the slot after the small zone: [2, 1, 3, 5, 7, 9]. The pivot 3 is in place, with smaller items on its left and larger on its right.

```python
def partition(a, lo, hi):
    pivot = a[hi]
    i = lo
    for j in range(lo, hi):
        if a[j] <= pivot:
            a[i], a[j] = a[j], a[i]
            i += 1
    a[i], a[hi] = a[hi], a[i]
    return i

def quicksort(a, lo, hi):
    if lo < hi:
        p = partition(a, lo, hi)
        quicksort(a, lo, p - 1)
        quicksort(a, p + 1, hi)
```

The **average case is O(n log n)**. A typical pivot lands somewhere reasonable, so the sizes shrink geometrically: about log n levels, each doing O(n) partitioning work in total.

The **worst case is O(n^2)**. If the pivot is always the smallest or largest item, the split is 0 and n - 1, so there are n levels of O(n) work. With a first-element or last-element pivot this happens on already sorted input, which is a very common input. Hence the standard defences: a **random pivot** or **median-of-three** (the median of the first, middle and last items). Both make consistently bad splits unlikely, whereas always using the first element, the largest element or the array length would not help. Note that O(n^2) is rare with random pivots, which is why the average case is the one people quote.

Quicksort is in place, using only the recursion stack, and it has good cache behaviour, which is why it is often fastest in practice. It is not stable, because partitioning swaps items over long distances.

## Heap sort, stability and TimSort

A **heap** is a binary tree stored in an array where every parent is at least as large as its children (a max-heap), so the largest item sits at the root. **Heap sort** has two phases. First turn the array into a max-heap in place. Then repeatedly swap the root (the largest) with the last item of the heap, shrink the heap by one, and sift the new root down to restore the heap property. The largest items pile up at the end in order. Both phases are O(n log n) in every case.

Heap sort is **in place** (O(1) extra space) but **not stable**. Swapping the root with the last element moves an item across the array and can jump it over an equal item, reordering equal keys.

**Stability** means equal keys keep their input order. It matters when you sort by one field and want an earlier sort by another field preserved: sort people by name, then stably by age, and people of the same age stay in name order. The summary for the usual implementations:

| Sort | Stable | Extra space |
|---|---|---|
| Merge sort | yes | O(n) |
| Quicksort | no | O(log n) |
| Heap sort | no | O(1) |
| Selection sort | no | O(1) |
| Insertion sort | yes | O(1) |

Of merge sort, heap sort, quicksort and selection sort, only **merge sort** is stable, because it takes from the left run first on ties. The other three swap over a distance.

**TimSort** is the sort behind Python's `sorted()` and Java's sorts on object arrays. It is a **stable hybrid of merge sort and insertion sort**. It scans for natural runs (stretches already ascending or descending), extends short runs to a minimum length using insertion sort, then merges runs in a smart order. It is O(n log n) worst case and close to O(n) on data that is already mostly ordered. Stability is why Python's `sorted(people, key=...)` lets you chain sorts.

## Sorting lower bound and linear sorts

Can a comparison sort beat n log n? No. Picture the algorithm as a **decision tree**: each internal node is a comparison with two outcomes, and each leaf is a final ordering. To be correct for every input, the tree needs a leaf for each of the n! possible orderings. A binary tree with n! leaves has height at least log2(n!), and log2(n!) grows like n log n. So every comparison sort needs **Omega(n log n)** comparisons in the worst case. Omega means "at least".

The loophole is to stop comparing. **Counting sort** sorts n items whose keys are integers in 0..k. Make an array `count` of size k + 1. One pass counts how many items have each key. Then take prefix sums: `count[v]` becomes the number of items with key less than or equal to v, which tells you where each key's block ends in the output. Finally place the items. Counting costs O(n), the prefix sums O(k), the placement O(n), so the total is **O(n + k)**. Not being comparison-based, it beats n log n when k is small, and it is useless when k is huge.

```python
def counting_sort(a, k):
    count = [0] * (k + 1)
    for x in a:
        count[x] += 1
    out = []
    for v in range(k + 1):
        out += [v] * count[v]
    return out
```

That version sorts bare integers. The full version, which places records by walking the input from the right using the prefix sums, is stable, and that stability is exactly what radix sort needs.

**Radix sort** sorts numbers digit by digit, from the least significant digit to the most. Each pass is a stable counting sort on one digit, and stability is what lets earlier passes survive. Trace [170, 45, 75, 90]: sort by the units digit, giving [170, 90, 45, 75]; then by the tens digit, giving [45, 170, 75, 90]; then by the hundreds, giving [45, 75, 90, 170]. With d digits in base k, there are d passes of O(n + k), so the total is **O(d * (n + k))**. That is excellent for fixed-width keys such as 32-bit integers, but it is worse than a comparison sort when keys are very long, because d grows.

## Binary search

**Binary search** finds a target in a **sorted** array by repeatedly halving the search range. Look at the middle. If it equals the target, done. If the middle is too small, the target can only be in the right half, so discard the left half and the middle. If too big, discard the right half. The requirement is order: discarding half is only justified because sorted data tells you which half cannot contain the target. More generally the data must be **monotonic** (see the "answer" trick below).

![binary search halves the range](img/alg-binsearch.png)

Trace on [2, 5, 8, 12, 16, 23, 38, 56] searching for 38. Range is indexes 0..7, mid = 3, value 12, too small, so the range becomes 4..7. Mid = 5, value 23, too small, range 6..7. Mid = 6, value 38, found. Three steps for eight items.

```python
def search(a, target):
    lo, hi = 0, len(a) - 1
    while lo <= hi:
        mid = lo + (hi - lo) // 2
        if a[mid] == target:
            return mid
        if a[mid] < target:
            lo = mid + 1
        else:
            hi = mid - 1
    return -1
```

The time is **O(log n)**. Each step halves the range, so at most log2 n steps happen: a million items need about 20. This is the recurrence T(n) = T(n/2) + O(1). A linear scan would be O(n).

The midpoint line has a famous bug. Writing `(lo + hi) / 2` can overflow: in a language with 32-bit ints, if lo and hi are both near two billion then lo + hi exceeds the maximum and wraps negative. The **overflow-safe midpoint** is `lo + (hi - lo) / 2`, which adds half the gap to lo and can never exceed hi. Python integers do not overflow, but Java, C and C++ interviewers still ask.

**Binary search on the answer** is the pattern behind many hard-looking questions ("smallest capacity that ships all packages in D days", "minimum eating speed"). The input is not sorted, but you can write a function `ok(x)` that says whether answer x is feasible, and that check is **monotonic**: once it becomes true it stays true as x grows (false, false, false, true, true, true). That is the same shape as a sorted array, so you binary search the range of possible answers for the first true.

```python
def min_ok(lo, hi, ok):
    while lo < hi:
        mid = lo + (hi - lo) // 2
        if ok(mid):
            hi = mid
        else:
            lo = mid + 1
    return lo
```

The input does not need to be sorted, only the check's result must flip once. Total time is O(log(range) * cost of one check).

## Quickselect and median of medians

**Selection** means finding the kth smallest item without sorting everything. **Quickselect** reuses quicksort's partition. Partition around a pivot, which lands at index p. If p equals the target index, you are done. If the target index is smaller, the answer is in the left part; otherwise it is in the right part. Unlike quicksort you recurse into only one side.

Trace: find the 2nd smallest (index 1) of [5, 2, 9, 1, 7, 3]. Partitioning around 3 gives [2, 1, 3, 5, 7, 9] with the pivot at index 2. The target index 1 is smaller, so look at the left part [2, 1], partition around 1 to get [1, 2], pivot at index 0, target is to its right, so recurse on [2]: the answer is 2.

```python
def select(a, lo, hi, k):
    while True:
        p = partition(a, lo, hi)
        if p == k:
            return a[p]
        if k < p:
            hi = p - 1
        else:
            lo = p + 1
```

The **average time is O(n)**. With reasonable pivots the work is about n + n/2 + n/4 + ... which is a geometric series summing to 2n. The worst case, if the pivot is always extreme, is O(n^2), the same flaw as quicksort, mitigated by random pivots.

**Median of medians** is the trick that removes the bad case. Split the items into groups of five, find each group's median, then take the median of those medians recursively as the pivot. That pivot is guaranteed to lie in the middle part of the data (roughly between the 30th and 70th percentile), so each partition discards a constant fraction of the items. The result is selection in **O(n) worst case**, though with a big constant, so in practice people use random pivots and accept the tiny risk.

## BFS and DFS

A **graph** is vertices joined by edges. The usual storage is an **adjacency list**: for each vertex, the list of its neighbours. The two basic ways to explore it differ only in which structure holds the vertices waiting to be visited.

**Breadth-first search (BFS)** explores in layers: the start, then everything one edge away, then everything two edges away, and so on. It uses a **queue**: first in, first out, so older discoveries are processed before newer ones, which is what keeps the layers in order. **Depth-first search (DFS)** follows one path as far as it can, then backs up and tries the next branch. It uses a **stack**: last in, first out, so the newest discovery is explored next. Recursive DFS uses the call stack for this; **iterative DFS** uses an explicit stack.

![BFS by layers, DFS by depth](img/alg-bfsdfs.png)

On the small tree in the picture, starting at A, BFS visits A B C D E F: the layers in order. DFS visits A B D E C F: all the way down B's side before touching C.

```python
from collections import deque

def bfs(g, s):
    seen, q = {s}, deque([s])
    while q:
        u = q.popleft()
        for v in g[u]:
            if v not in seen:
                seen.add(v)
                q.append(v)

def dfs(g, s):
    seen, st = set(), [s]
    while st:
        u = st.pop()
        if u in seen:
            continue
        seen.add(u)
        for v in g[u]:
            st.append(v)
```

Both visit each vertex once and scan each adjacency list once, so the time is **O(V + E)**. A cost like O(V * E) would wrongly suggest scanning every edge for every vertex.

BFS finds **shortest paths in an unweighted graph**. Because it reaches vertices in order of edge count from the source, the first time it reaches a vertex is by a path with the fewest edges. Record each vertex's distance as the parent's distance plus one. DFS gives no such guarantee: it can find a long winding path first. So use BFS for "fewest moves", "minimum steps" and word-ladder questions, and DFS for exploring everything, finding connected components, detecting cycles and backtracking.

## Shortest paths

When edges have weights, BFS is not enough. **Dijkstra's algorithm** finds the shortest distance from a source to every vertex, and it is greedy. Keep a tentative distance for every vertex, starting at infinity except the source at 0. Repeatedly take the unfinished vertex with the smallest tentative distance, declare it final, and **relax** its outgoing edges: if going through it gives a neighbour a shorter route, update the neighbour.

![Dijkstra on a small weighted graph](img/alg-dijkstra.png)

Trace on the picture, from A. Distances start A=0, others infinity. Take A (0): relax B to 4 and C to 1. Take C (1): relax B to 1 + 2 = 3 (better than 4) and D to 1 + 5 = 6. Take B (3): relax D to 3 + 1 = 4. Take D (4). Final: A 0, C 1, B 3, D 4. Note that the direct edge A to B (weight 4) lost to the route through C.

```python
import heapq

def dijkstra(g, s):
    dist = {s: 0}
    pq = [(0, s)]
    while pq:
        d, u = heapq.heappop(pq)
        if d > dist.get(u, float("inf")):
            continue
        for v, w in g[u]:
            nd = d + w
            if nd < dist.get(v, float("inf")):
                dist[v] = nd
                heapq.heappush(pq, (nd, v))
    return dist
```

Dijkstra requires edge weights to be **non-negative**. The greedy step says that once the closest unfinished vertex is taken, nothing can improve it, because any other route is at least as long already and adding edges only adds distance. A negative edge breaks this: a later route could shave distance off a vertex you already finalised. Integer weights, distinct weights or small weights are irrelevant.

With a **binary heap** as the priority queue the time is **O((V + E) log V)**: each edge may cause one heap push costing O(log V), and each vertex is popped once. An array-based version that scans for the minimum is O(V^2).

**Bellman-Ford** handles **negative edges**. It simply relaxes every edge, and does that V - 1 times. A shortest path has at most V - 1 edges, so after round i all shortest paths using i edges are correct. The cost is **O(VE)**. Since it never finalises a vertex greedily, negative weights do not break it. If a Vth round still improves something, there is a **negative cycle** (a loop with negative total weight, making "shortest" meaningless), so it can detect those too.

**Floyd-Warshall** computes shortest paths between all pairs. It uses three nested loops: for each intermediate vertex k, for each pair i, j, check whether going i to k to j is shorter than the current best for i to j. That is V * V * V, so **O(V^3)**. It handles negative edges but not negative cycles.

**A\*** is Dijkstra with a guide. It orders the queue by g + h, where g is the cost so far and h is a **heuristic** guess of the cost remaining (for example straight-line distance on a map). It is guaranteed to return an optimal path when the heuristic is **admissible**, meaning it never overestimates the true remaining cost. Then the first time the goal is popped, no cheaper path can still be hiding. A heuristic of always zero is admissible but reduces A* to Dijkstra; one that overestimates can mislead it into a worse path.

## Topological sort and cycles

A **topological order** lists the vertices of a directed graph so that every edge points forwards: if there is an edge u to v then u comes before v. Think of course prerequisites or build dependencies. It exists only for a **directed acyclic graph (DAG)**. A cycle makes it impossible (A needs B needs A), and undirected edges have no direction to respect.

**Kahn's algorithm** builds the order directly. The **in-degree** of a vertex is the number of edges pointing into it. A vertex with in-degree 0 has no unmet prerequisites, so it can go next. Repeatedly take such a vertex, output it, and decrement the in-degree of everything it points to, which may create new zeros.

Trace on edges A to B, A to C, B to D, C to D. In-degrees: A 0, B 1, C 1, D 2. Output A; B and C drop to 0. Output B; D drops to 1. Output C; D drops to 0. Output D. Order: A B C D. If the queue runs dry before every vertex is output, the rest are stuck in a cycle.

```python
from collections import deque

def topo(n, edges):
    g = [[] for _ in range(n)]
    indeg = [0] * n
    for u, v in edges:
        g[u].append(v)
        indeg[v] += 1
    q = deque(i for i in range(n) if indeg[i] == 0)
    order = []
    while q:
        u = q.popleft()
        order.append(u)
        for v in g[u]:
            indeg[v] -= 1
            if indeg[v] == 0:
                q.append(v)
    return order if len(order) == n else None
```

The time is **O(V + E)**. Each vertex is queued once and each edge decremented once. The DFS-based version (output vertices in reverse order of finishing) has the same cost.

To **detect a cycle in a directed graph with DFS**, track three states: unvisited, on the **recursion stack** (currently being explored), and finished. A **back edge** to a vertex that is still on the recursion stack closes a loop, so it means a cycle. An edge to a vertex that is merely visited and already finished is a harmless cross or forward edge: two paths reaching the same vertex is not a cycle (a diamond A to B to D and A to C to D has none). So "an edge to any visited node" is too broad a test for directed graphs.

## Minimum spanning trees

A **spanning tree** connects all V vertices of a connected undirected graph using V - 1 edges and no cycles. The **minimum spanning tree (MST)** is the one with the smallest total weight, for example the cheapest cabling that links every office. Both classic algorithms are greedy.

**Kruskal's algorithm** sorts all edges by weight, then goes through them cheapest first, adding an edge unless it would form a cycle. To test for a cycle quickly it uses **union-find** (disjoint sets), which tracks which component each vertex is in. `find(x)` returns the representative of x's set, and `union(a, b)` merges two sets. An edge whose endpoints already share a representative would close a loop, so skip it. With path compression and union by size each operation is nearly constant time.

```python
def find(p, x):
    while p[x] != x:
        p[x] = p[p[x]]
        x = p[x]
    return x

def kruskal(n, edges):
    p = list(range(n))
    total = 0
    for w, a, b in sorted(edges):
        ra, rb = find(p, a), find(p, b)
        if ra != rb:
            p[ra] = rb
            total += w
    return total
```

Trace on edges (1: A-B), (2: B-C), (3: A-C), (4: C-D). Take A-B: different components, add. Take B-C, add. A-C: A and C are now in the same component, skip. C-D: add. Total 1 + 2 + 4 = 7. Sorting dominates, so the time is O(E log E).

**Prim's algorithm** grows a single tree outward instead. Start at any vertex. Repeatedly add the **cheapest edge leaving the tree** (one end in, one end out). A **min-heap of edges** supplies that cheapest edge in O(log E). It looks just like Dijkstra, but the priority is the edge weight alone, not the distance from the source. Kruskal needs union-find; Prim needs a heap. Total time O(E log V).

## Dynamic programming basics

**Dynamic programming (DP)** solves a problem by breaking it into smaller subproblems and reusing answers rather than recomputing them. It applies when the problem has two properties. **Overlapping subproblems**: the same smaller problem is needed again and again, so caching pays off. **Optimal substructure**: an optimal answer is built from optimal answers to subproblems. Without overlap, you just have divide and conquer (merge sort never repeats a subproblem, so caching would not help).

The poster child is Fibonacci, where fib(n) = fib(n-1) + fib(n-2). The naive recursion recomputes constantly.

![naive Fibonacci recomputes fib(2)](img/alg-fibtree.png)

In the call tree for fib(4), fib(2) is computed twice, and the repeats multiply as n grows. The recurrence T(n) = T(n-1) + T(n-2) + O(1) makes the number of calls grow like phi^n, about 1.618^n: **exponential**. Not O(n), and not polynomial.

There are two styles. **Memoisation** is **top-down**: write the natural recursion, and cache each subproblem's result the first time it is computed, so later calls just look it up.

```python
def fib(n, memo={}):
    if n < 2:
        return n
    if n not in memo:
        memo[n] = fib(n - 1) + fib(n - 2)
    return memo[n]
```

With the cache there are only n distinct subproblems, each computed once with O(1) work beyond its recursive calls, so **memoised Fibonacci is O(n)**.

**Tabulation** is **bottom-up**: start from the base cases and fill a table with loops in dependency order, with no recursion. You must decide the order yourself so that every cell's inputs are ready before it.

```python
def fib(n):
    if n < 2:
        return n
    prev, cur = 0, 1
    for _ in range(n - 1):
        prev, cur = cur, prev + cur
    return cur
```

The same O(n) time, and since only the last two cells matter, O(1) space. Tabulation avoids recursion depth limits; memoisation is often easier to write and only computes needed states.

A recipe for any DP: define the state (what do the table's indexes mean?), write the recurrence (how does a cell depend on earlier cells?), set the base cases, fix the fill order, and read the answer. The time is usually number of states times work per state.

## Classic DP problems

**0/1 knapsack**: n items each with a weight and a value, a bag of capacity W, and each item is taken or left (0 or 1 times). State: `best[i][c]` is the maximum value using the first i items with capacity c. For item i, either skip it, giving `best[i-1][c]`, or take it, giving `value + best[i-1][c - weight]` if it fits. Take the larger. The table has n * W cells, each O(1), so the time is **O(nW)**. This is called pseudo-polynomial: W is a numeric value, and the input only takes log W bits to write, so it is exponential in the input size.

```python
def knapsack(items, W):
    best = [0] * (W + 1)
    for wt, val in items:
        for c in range(W, wt - 1, -1):
            best[c] = max(best[c],
                          val + best[c - wt])
    return best[W]
```

The loop over c runs downwards so that each item is used at most once.

**Longest common subsequence (LCS)** of two strings: the longest sequence of characters appearing in both in the same order, not necessarily adjacent. State: `L[i][j]` is the LCS length of the first i characters of s and the first j of t. If the characters s[i] and t[j] match, then `L[i][j] = L[i-1][j-1] + 1`. Otherwise `L[i][j] = max(L[i-1][j], L[i][j-1])`: drop a character from one string or the other.

![LCS table for ABCD and ACD](img/alg-lcs.png)

In the table, row letters are from ABCD and column letters from ACD. Reading the bottom-right cell gives 3, the LCS "ACD". Red cells mark matches, and tracing back from the corner through matches recovers the subsequence. With m and n the string lengths there are m * n cells, each O(1), so **O(mn)**. Without caching the recursion is exponential.

```python
def lcs(s, t):
    m, n = len(s), len(t)
    L = [[0] * (n + 1) for _ in range(m + 1)]
    for i in range(1, m + 1):
        for j in range(1, n + 1):
            if s[i-1] == t[j-1]:
                L[i][j] = L[i-1][j-1] + 1
            else:
                L[i][j] = max(L[i-1][j],
                              L[i][j-1])
    return L[m][n]
```

**Edit distance** (Levenshtein) is the fewest single-character insertions, deletions and replacements turning s into t. It uses the same (i, j) prefix grid. `D[i][j]` is the cost to convert the first i characters of s into the first j of t. If the characters match, copy `D[i-1][j-1]`. Otherwise it is 1 plus the minimum of three neighbours: `D[i-1][j]` (delete), `D[i][j-1]` (insert) and `D[i-1][j-1]` (replace). The first row and column are the base cases (turning a string into the empty one takes its length in deletions). m * n cells at O(1) each: **O(mn)**.

**Coin change** asks for the minimum number of coins summing to amount A from k coin types. State: `dp[a]` is the fewest coins for amount a, with `dp[0] = 0`. For each a from 1 to A, try every coin c that is at most a, and take `min(dp[a - c] + 1)`. There is one cell per amount and each tries k coins, so **O(A * k)**. Brute-force enumeration of coin combinations would be about k^A.

```python
def coin_change(coins, A):
    INF = float("inf")
    dp = [0] + [INF] * A
    for a in range(1, A + 1):
        for c in coins:
            if c <= a:
                dp[a] = min(dp[a], dp[a-c] + 1)
    return dp[A] if dp[A] < INF else -1
```

**Kadane's algorithm** finds the **maximum subarray sum** in one pass. State: the best sum of a subarray that ends at the current position. At each element x you either extend the previous subarray or start fresh at x, so `best_here = max(x, best_here + x)`, and the answer is the largest best_here seen. Trace [2, -5, 3, 4]: here = 2 (global 2); x = -5: max(-5, -3) = -3 (global 2); x = 3: max(3, 0) = 3 (global 3); x = 4: max(4, 7) = 7 (global 7). The answer is 7, from the subarray [3, 4]. One pass, O(n) time, O(1) space.

```python
def kadane(a):
    here = best = a[0]
    for x in a[1:]:
        here = max(x, here + x)
        best = max(best, here)
    return best
```

## Greedy algorithms

A **greedy algorithm** builds a solution by always taking the choice that looks best right now, and never reconsiders. It is fast and simple, but only correct for some problems. It is valid when the problem has the **greedy-choice property** (some locally best pick can always be extended to an optimal solution) and **optimal substructure** (what remains after the pick is a smaller problem of the same kind). Without the greedy-choice property, locally good picks can lock you out of the optimum, and you need DP instead.

The classic failure is **coin change with coins {1, 3, 4} and amount 6**. Largest-first greedy takes 4, leaving 2, which needs 1 + 1: three coins, 4 + 1 + 1. But 3 + 3 uses only two coins. Greedy happens to work for standard currencies (1, 2, 5, 10, ...) but that is a property of those coin systems, not of the method. When greedy is suspect, try to find a counterexample on tiny input; if you find one, switch to DP.

**Activity selection** (interval scheduling): given activities with start and finish times, choose the most that do not overlap. The right greedy rule is **earliest finish time**: sort by finish, take the first, then repeatedly take the next activity that starts after the last chosen one ends. Finishing early leaves the most room for the rest, and an **exchange argument** proves it: take any optimal solution and swap its first activity for the earliest-finishing one; nothing conflicts, and the count is the same. The tempting alternatives fail. Earliest start can be one huge activity blocking everything. Shortest duration can be a short activity sitting in the middle that blocks two others.

```python
def max_activities(iv):
    iv.sort(key=lambda p: p[1])
    count, end = 0, float("-inf")
    for s, f in iv:
        if s >= end:
            count += 1
            end = f
    return count
```

**Huffman coding** compresses text by giving frequent characters short bit codes. Greedy rule: repeatedly take the two lowest-frequency nodes and merge them under a new parent whose frequency is their sum. Repeat until one tree remains; reading left and right edges as 0 and 1 gives each character's code. Trace frequencies a:5, b:2, c:1, d:1. Merge c and d into 2. Merge that 2 with b's 2 into 4. Merge 4 with a's 5 into 9. The rare letters end up deep (long codes), and a sits at depth one. The structure that supplies the two smallest each time is a **min-heap of frequencies**, costing O(log n) per extraction, so the total is O(n log n).

## Two pointers and sliding window

The **two pointers** pattern replaces a nested loop with two indexes that move in a coordinated way. Classic case: **two-sum on a sorted array**. Put `l` at the start and `r` at the end. Look at a[l] + a[r]. If the sum is too small, the only way to increase it is to move l up (r is already as big as it can usefully be). If too big, move r down. If equal, done. Each step moves one pointer inward and a pointer never goes back, so there are at most n steps in total: **O(n)**, given the array is already sorted. The brute-force pair check is O(n^2).

```python
def two_sum_sorted(a, target):
    l, r = 0, len(a) - 1
    while l < r:
        s = a[l] + a[r]
        if s == target:
            return l, r
        if s < target:
            l += 1
        else:
            r -= 1
    return None
```

The **sliding window** pattern keeps a contiguous range [l, r] and moves it along the array, updating a running value instead of recomputing it. For the **maximum sum of a size-k subarray**: compute the first window's sum, then to slide by one, add the new element entering on the right and subtract the one leaving on the left. That is O(1) per move, so **O(n)** overall. Recomputing each window from scratch would be O(nk).

![fixed size window slides by one](img/alg-window.png)

On [2, 1, 5, 1, 3, 2] with k = 3 the window sums are 8, 7, 9, 6, so the answer is 9. Each step is one addition and one subtraction.

```python
def max_window(a, k):
    s = sum(a[:k])
    best = s
    for i in range(k, len(a)):
        s += a[i] - a[i - k]
        best = max(best, s)
    return best
```

Windows can also be **variable size**. For the **longest substring without repeating characters**, grow the window by moving r to the right and tracking the characters inside with a set (or a map of last positions). When the new character is already in the window, shrink from the left, removing characters, until the duplicate is gone. Trace "abcab": window "abc" (length 3); the next character a is a repeat, so drop a from the left, window "bca"; next b is a repeat, drop b, window "cab". Longest is 3. Each character enters the window once and leaves at most once, so it is **O(n)** despite the nested-looking loops.

```python
def longest_unique(s):
    seen, l, best = set(), 0, 0
    for r, ch in enumerate(s):
        while ch in seen:
            seen.remove(s[l])
            l += 1
        seen.add(ch)
        best = max(best, r - l + 1)
    return best
```

Reach for two pointers when the data is sorted or you are looking for a pair; reach for a sliding window when the question asks about a contiguous subarray or substring.

## Backtracking and counting

**Backtracking** is DFS over the space of partial solutions. Build a candidate one decision at a time. Each step is: **choose** an option, **explore** by recursing, then **undo** the choice so the next option starts clean. Whenever a partial solution cannot possibly work, stop and go back, which is called **pruning**, and is what makes it faster than blind enumeration. Typical uses are permutations, subsets, N-Queens, sudoku and word search.

```python
def permutations(items):
    out, cur, used = [], [], [False] * len(items)
    def go():
        if len(cur) == len(items):
            out.append(cur[:])
            return
        for i, x in enumerate(items):
            if not used[i]:
                used[i] = True
                cur.append(x)
                go()
                cur.pop()
                used[i] = False
    go()
    return out
```

The three lines `used[i] = True; cur.append(x); go()` choose and explore, and the two after undo. Forgetting the undo is the most common bug.

Backtracking cost is the size of the search space, so know the counts. The number of **permutations** of n distinct items is **n!**: n choices for the first slot, n - 1 for the next, and so on, n * (n-1) * ... * 1. For n = 10 that is 3,628,800, which is already heavy. The number of **subsets** of an n-element set is **2^n**: each element is independently in or out, giving 2 * 2 * ... * 2 choices, including the empty set and the full set. For n = 20 that is about a million. These figures tell you roughly how large n can be before brute force is too slow (about 10 for n!, about 20 to 25 for 2^n), and 2^n counts subsets, not orderings.

## Recursion depth on the JVM

Recursion is natural for trees, DFS, divide and conquer and backtracking, but each call occupies a **stack frame** holding its parameters, locals and return address. The thread's stack has a fixed size. In Java the default is roughly 512 KB to 1 MB, so a few thousand to tens of thousands of frames. Recursing too deep, for example a naive DFS down a linked chain of 100,000 nodes or a recursion with a missing base case, throws **StackOverflowError**. This happens long before the heap runs out; it is not an OutOfMemoryError, a NullPointerException or an ArithmeticException.

A **tail call** is a recursive call that is the very last thing a function does, so nothing is left to do after it returns. A compiler could reuse the same frame, which is **tail-call optimisation (TCO)**, turning the recursion into a loop. But the **JVM does not do tail-call optimisation**: HotSpot keeps one frame per call even when the method is tail-recursive. Scala and Kotlin (with the `tailrec` keyword) do the transformation at compile time, rewriting it as a loop before it ever reaches the JVM. Python does not do TCO either, and its default recursion limit is about 1000.

The practical fixes when depth could be huge are to convert the recursion to a loop with an explicit stack (as in the iterative DFS earlier), to use bottom-up DP in place of memoised recursion, or, as a last resort, to run in a thread created with a bigger stack size.
