# Data Structures for Interviews

A **data structure** is a way of arranging data in memory so that some operations are cheap. Every structure trades one cost against another, and interview questions mostly ask which trade you are making. Costs are written in Big-O: O(1) is constant, O(log n) grows very slowly, O(n) grows in step with the number of items n, and O(n log n) and O(n^2) grow faster. Keep one picture in mind throughout: memory is a long row of numbered boxes, and a structure is a rule for which boxes hold what.

## Arrays and Memory

An **array** stores its elements in one **contiguous** block of memory, back to back. If the first element sits at address base and each element takes s bytes, element i sits at base + i * s. The computer does one multiplication, one addition and one load, whatever the size of the array, so reading `arr[i]` is **O(1)** random access. It never scans from the start.

```text
index:    0    1    2    3    4
address: 100  104  108  112  116     (4-byte ints, base = 100)
arr[3] is at 100 + 3 * 4 = 112
```

The same layout makes the array bad at inserting in the middle. To put a new value at index k, every element from k onwards must shift one slot right to make room. That is about n - k moves, and on average about n/2, so a **middle insert is O(n)**. Deleting from the middle has the same cost, shifting left. Inserting at the very end needs no shifting, so it is O(1) as long as spare room exists.

```python
a = [10, 20, 30, 40]
a.insert(1, 15)   # 30 and 40 and 20 all shift right: O(n)
print(a)          # [10, 15, 20, 30, 40]
```

Contiguity has a bonus: neighbouring elements share cache lines, so scanning an array is fast in practice, not just in theory. Remember the pair: arrays win at index access and lose at inserting or deleting anywhere except the end.

![array and linked list in memory](img/ds-array-vs-list.png)

## Dynamic Arrays

A plain array has a fixed size. A **dynamic array** (Python `list`, Java `ArrayList`, C++ `vector`) wraps one and grows on demand. It keeps a capacity bigger than the current size. An **append** writes into the next free slot. When the array is full, it allocates a new array, usually twice as big, copies everything over and carries on.

One resize costs O(n), which sounds bad. But consider the doubling pattern for capacities 1, 2, 4, 8 and so on up to n. The copy work is 1 + 2 + 4 + ... + n/2, which is a **geometric series** that sums to less than n. So n appends cost O(n) in total, and the average cost per append is **amortised O(1)**. Amortised means averaged over a whole sequence of operations. A single unlucky append is still O(n) in the worst case, but those are rare enough that they average out.

This is exactly why the array **grows geometrically** (multiplying by a factor like 2 or 1.5) instead of by a fixed amount. Growing by a constant, say 10 slots, would trigger a resize every 10 appends, each copying everything, giving O(n^2) total work. The price of the geometric rule is wasted memory, since up to half the array can sit unused, and the array does not avoid copying, it just makes copying rare. Lookups stay O(1) because the layout is still contiguous.

```python
cap, size, copies = 1, 0, 0
for _ in range(1000):
    if size == cap:
        copies += size   # copy every element to the new array
        cap *= 2
    size += 1
print(copies)            # 1023, about n, not n^2
```

## Linked Lists

A **linked list** stores each element in its own **node**, which holds a value and a pointer to the next node. The nodes can be anywhere in memory. You hold a **head** pointer to the first node and follow `next` pointers to walk the list. There is no index arithmetic, so reaching the i-th element costs O(i).

The reward is cheap restructuring. To insert at the head of a **singly linked list**, make a new node, point its `next` at the old head, then move head to the new node. That is a fixed number of pointer writes, so **O(1)**, with no traversal and no shifting. Inserting at the tail without a tail pointer would need a walk to the end, which is O(n).

```python
class Node:
    def __init__(self, val, nxt=None):
        self.val, self.next = val, nxt

head = Node(2, Node(3))
head = Node(1, head)      # insert at head: O(1)
```

In a **doubly linked list** each node also has a `prev` pointer. If you already hold a pointer to a node, you can delete it in **O(1)**: set `node.prev.next = node.next` and `node.next.prev = node.prev`. You never search for the predecessor, which a singly linked list would have to do by walking from the head. The catch is the extra pointer per node, and that you still need a pointer to the node in the first place.

Two pointer tricks appear constantly. To find the middle of a singly linked list in one pass, use **slow and fast pointers**: advance slow by one node and fast by two. When fast reaches the end, slow is at the middle, and you never needed the length.

```python
slow = fast = head
while fast and fast.next:
    slow = slow.next
    fast = fast.next.next
# slow is the middle
```

To **detect a cycle** with O(1) extra space, use the same two pointers, known as **Floyd's tortoise and hare**. If the list loops, the fast pointer laps the slow one and they meet. If the list ends, fast hits null. Storing visited nodes in a hash set also works, but it costs O(n) space, which is the thing the O(1) version avoids.

## Stacks, Queues, Deques

A **stack** adds and removes at the same end, like a pile of plates. The last item pushed is the first popped, so the order is **LIFO** (last in, first out). A **queue** adds at the back and removes from the front, like people in a line, so the oldest item leaves first: **FIFO** (first in, first out). Both support their two main operations in O(1).

A **deque** (double-ended queue) allows adding and removing at both ends, all in O(1). It is usually built as a ring buffer or as a list of blocks with head and tail access. The middle is not cheap. Python's `collections.deque` and Java's `ArrayDeque` are deques, and in practice you use them as both stacks and queues.

A queue can be built as a **circular buffer**: a fixed array plus a `head` index and a `tail` index. Enqueue writes at tail and advances it, dequeue reads at head and advances it, and both indices wrap round with modulo (`(i + 1) % capacity`). Nothing ever shifts, and the array size stays fixed.

![circular buffer with head and tail](img/ds-ring-buffer.png)

```python
buf, head, tail, size = [None] * 4, 0, 0, 0
def enqueue(x):
    global tail, size
    buf[tail] = x; tail = (tail + 1) % 4; size += 1
def dequeue():
    global head, size
    x = buf[head]; head = (head + 1) % 4; size -= 1
    return x
```

Stacks and queues each match a classic task. The **stack** fits anything where the most recent unfinished thing must be dealt with first. In **balanced parentheses** checking you push every opener and, on a closer, pop and check it matches. The most recent unmatched opener must be the one closed, which is LIFO. A queue fits anything that proceeds in waves, like **level-order traversal** of a tree.

The **monotonic stack** keeps its contents in sorted order by popping items that break the order. For "next greater element", scan left to right: while the new value is bigger than the stack top, pop the top, since the new value is its answer, then push the new value. It looks like a loop inside a loop, but each element is pushed once and popped once, so the total is **O(n)**, not n^2.

```python
def next_greater(a):
    res, st = [-1] * len(a), []      # st holds indices
    for i, v in enumerate(a):
        while st and a[st[-1]] < v:
            res[st.pop()] = v
        st.append(i)
    return res
```

## Hash Maps

A **hash map** (dictionary, `HashMap`, `unordered_map`) stores key-value pairs and finds a key without searching. It keeps an array of **buckets**. To store or find a key, it runs a **hash function** that turns the key into an integer, then takes `hash mod m` (m is the number of buckets) to get a bucket index. It jumps straight to that bucket. With a decent hash function and short buckets, lookup, insert and delete are **average-case O(1)**.

```python
m = 8
index = hash("cat") % m     # same key gives the same index every time
```

Two rules define a good **hash function**. It must be **deterministic**: the same key always gives the same hash, otherwise you could never find what you stored. And it should spread keys **uniformly** across buckets so no bucket gets crowded. It does not have to be injective (no two keys sharing a hash), because that is impossible when there are more possible keys than hash values. It does not have to be reversible either. A random result on every call would break determinism.

This leads to the rule that **equal keys must have equal hashes**. The bucket is picked from the hash. If two equal keys hashed differently, you could store a key in one bucket and later search for its equal in another, and miss it. This is why in Java you must override `hashCode` whenever you override `equals`. The reverse is allowed: unequal keys may share a hash.

## Collisions and Load Factor

Two different keys can land in the same bucket, which is called a **hash collision**. With more keys than buckets this is unavoidable, so every hash map has a collision strategy. There are two families.

**Separate chaining** keeps a list in each bucket. Colliding keys are appended to the bucket's list, and a lookup scans that list. **Open addressing** stores entries in the table array itself. On a collision it probes other slots in a fixed pattern until it finds a free one. **Linear probing** is the simplest: try slot i, then i + 1, i + 2 and so on, wrapping round. Bucket linked lists are chaining, not open addressing.

If every key collides into one bucket, the map degrades into a single list and a lookup scans up to n entries, so the **worst case is O(n)**. (Java 8 and later convert long chains into balanced trees, which gives O(log n), but with plain lists it is O(n).) Average O(1) is the usual claim and depends on keys being spread out.

![hash table with chaining](img/ds-hash-chaining.png)

How crowded the table is gets measured by the **load factor**: entries divided by buckets, n / m. A higher load factor means longer chains or longer probe sequences. To keep it low the table **resizes** when the load factor passes a threshold. Java's `HashMap` default is **0.75**: once size exceeds capacity * 0.75 it doubles the bucket count. That is a compromise between wasted memory (low threshold) and collision cost (high threshold).

A resize is **O(n)**, and it is a real rebuild, not a copy of the array. The bucket index is `hash mod m`, and m has changed, so almost every key belongs in a different bucket. Every entry must be rehashed and reinserted. Because the table doubles, resizes are rare, and the same geometric-series argument as for dynamic arrays applies: n inserts cost O(n) in total, so insert is **amortised O(1)**.

```text
m = 4:  hash 10 -> bucket 2     m = 8:  hash 10 -> bucket 2
        hash 13 -> bucket 1             hash 13 -> bucket 5
```

## Binary Trees

A **tree** is a set of nodes joined by edges with no cycles, where one node is the **root** and every other node has exactly one **parent**. A **binary tree** limits each node to at most two children, called left and right. A node with no children is a **leaf**. The **height** is the number of edges on the longest path from the root to a leaf, so a lone root has height 0.

Three counting facts come up often. First, a tree with n nodes has **n - 1 edges**. Every node except the root has exactly one edge up to its parent, which gives n - 1, and one extra edge would close a cycle. Second, a binary tree of height h has at most **2^(h+1) - 1 nodes**. A full tree has 1 node at depth 0, 2 at depth 1, 4 at depth 2, up to 2^h at depth h. The sum 1 + 2 + 4 + ... + 2^h is a geometric series equal to 2^(h+1) - 1. The bottom level alone holds 2^h.

Third, a **complete binary tree** fills every level fully except possibly the last, which fills left to right. With n nodes, the height h satisfies 2^h <= n <= 2^(h+1) - 1, so **h = floor(log2 n)**. This is why balanced trees are fast: n = 1,000,000 nodes fit in about 20 levels.

```text
        8            height 2, 7 nodes = 2^3 - 1
      /   \          6 edges = 7 - 1
     4     12
    / \   /  \
   2   6 10  14
```

## Tree Traversals

A **traversal** visits every node once. The three depth-first orders differ only in when the root is visited relative to its subtrees. **Pre-order** is root, left, right: the root comes before ("pre") its children. **In-order** is left, root, right. **Post-order** is left, right, root: the root comes after ("post") its children, which is what you need when children must be handled first, such as freeing a tree.

```python
def pre(n):
    if n: print(n.val); pre(n.left); pre(n.right)
def inorder(n):
    if n: inorder(n.left); print(n.val); inorder(n.right)
def post(n):
    if n: post(n.left); post(n.right); print(n.val)
```

On the tree from the last section, pre-order gives 8 4 2 6 12 10 14, in-order gives 2 4 6 8 10 12 14 and post-order gives 2 6 4 10 14 12 8. Depth-first traversal uses recursion, which is an implicit stack. You can also use an explicit stack.

**Level-order** traversal visits nodes depth by depth, left to right. It is breadth-first search, and it uses a **queue**. Pop a node, visit it, push its children on the back. Because a queue is FIFO, every node at depth d is processed before any node at depth d + 1. Swap the queue for a stack and you get depth-first order instead.

```python
from collections import deque
def level_order(root):
    q = deque([root])
    while q:
        n = q.popleft()
        print(n.val)
        for c in (n.left, n.right):
            if c: q.append(c)
```

## Binary Search Trees

A **binary search tree** (BST) is a binary tree with an ordering rule at every node: everything in the left subtree is smaller than the node, and everything in the right subtree is larger. To search, compare with the current node and go left or right. Each comparison discards one whole subtree.

If the tree is **balanced**, each step discards about half the remaining nodes, so the depth is about log2 n and search, insert and delete are **O(log n)**. O(1) would need hashing.

The rule gives a useful property: an **in-order traversal visits keys in sorted ascending order**. Left subtree is smaller, then the node, then the right subtree is larger, so printing left, node, right yields a sorted list. Level by level is BFS, and insertion order has nothing to do with it.

A plain BST has no balancing, and its shape depends on insertion order. Insert 1, 2, 3, 4, 5 in sorted order and each new key goes right of the last, so the tree is a **degenerate** chain of height n, effectively a linked list. Search is then **O(n)** in the worst case. Balanced trees exist to prevent exactly this.

![balanced and degenerate BST](img/ds-bst-shapes.png)

```text
insert 1,2,3,4:   1
                   \
                    2
                     \
                      3
                       \
                        4      height 3, search is O(n)
```

To **delete** a node with two children, you cannot just remove it. Replace its key with its **in-order successor** (the smallest key in its right subtree) or its **in-order predecessor** (the largest in its left subtree), then delete that node, which has at most one child. These are the nearest keys in value, so the ordering rule still holds. Deleting a leaf just removes it, and a node with one child is replaced by that child.

## Balanced Trees

A **self-balancing** BST repairs itself after inserts and deletes using **rotations**, local rewirings that change the shape but keep the BST ordering. This guarantees O(log n) height whatever the insertion order. Two kinds matter for interviews.

An **AVL tree** keeps the **height difference between the two subtrees of every node at most 1**. The balance factor (left height minus right height) must be -1, 0 or 1 at every node. If an insert breaks it, rotations at the lowest unbalanced node fix it. Equal node counts or equal leaf depth would be far stricter than AVL requires.

A **red-black tree** colours each node red or black and obeys rules: the root is black, a red node never has a red child, and every path from a node to its leaves has the same number of black nodes. Those rules mean the longest path can be at most twice the shortest, which bounds the height by **2 log2(n + 1)**. It is looser than AVL but still O(log n).

The comparison is a trade-off. AVL is **more strictly balanced** (height about 1.44 log2 n), so lookups are slightly faster. The cost is more rotations on insert and delete. Red-black is looser (up to 2 log2 n), so it does fewer rotations on updates, which is why library maps such as Java's `TreeMap` and C++'s `std::map` typically use it. Both guarantee O(log n) for search, insert and delete.

```text
AVL:        tighter balance -> faster lookups, more rotations on update
Red-black:  looser balance  -> slightly taller, fewer rotations on update
```

## Heaps

A **binary heap** is a complete binary tree with a **heap property**. In a **min-heap**, every parent is less than or equal to its children, so the smallest value is at the root. A max-heap is the mirror image. Note that siblings and cousins are not ordered relative to each other, only parent against child.

Because the tree is complete, it is stored in a plain **array** with no pointers. For **0-based** indexing, the children of index i are at **2i + 1 and 2i + 2**, and the parent is at (i - 1) // 2. (The rule 2i and 2i + 1 is for 1-based arrays, where the root is at index 1.)

![min-heap as a tree and as an array](img/ds-heap-array.png)

```text
min-heap [1, 3, 2, 7, 4, 5]
index:  0  1  2  3  4  5
        1
      /   \
     3     2         children of 1 are 2*1+1=3 and 2*1+2=4
    / \   /
   7   4 5
```

**Peeking** at the min is **O(1)**: it is the root, index 0, just a read. **Insert** puts the new item at the end of the array and **sifts up**, swapping with its parent while it is smaller. It climbs at most the height, about log2 n levels, so the worst case is **O(log n)** (the average is actually O(1), since most items stay near the bottom). **Extract-min** removes the root, moves the last element into its place and **sifts down**, swapping with the smaller child, along one path of length log2 n. That is **O(log n)**.

Searching for an arbitrary value is **O(n)**. The heap property only relates parent to child, so when you see a node you cannot rule out either subtree. You must scan every item. A heap is a tool for the extreme element, not for lookup.

Building a heap from n items by inserting one at a time costs O(n log n). **Heapify** does better: treat the array as a tree and sift down every non-leaf node, from the last one back to the root. Half the nodes are leaves and need no work, a quarter sift down at most one level, an eighth at most two, and so on. The total is the sum of heights, which works out to **O(n)**, not n log n.

A **priority queue** is an abstract type: add items with priorities, always remove the highest-priority one. It is usually implemented with a **binary heap**, which gives O(log n) insert and extract (Java `PriorityQueue`, C++ `priority_queue`, Python `heapq`). A sorted linked list would make one of the two operations O(n).

For the **top-k largest** of n items, keep a **min-heap of size k**. For each new item, push it, and if the heap now has more than k items, pop the smallest. At the end the heap holds the k largest. Each heap operation costs O(log k) and you do n of them, so **O(n log k)**. The min-heap is the right choice because the item you want to evict is the smallest of the current top k.

```python
import heapq
def top_k(nums, k):
    h = []
    for x in nums:
        heapq.heappush(h, x)
        if len(h) > k:
            heapq.heappop(h)     # drop the smallest
    return h
```

## Tries

A **trie** (prefix tree) stores strings one character per edge. Each node represents a prefix, and a flag on a node marks that a stored word ends there. Words that share a prefix share the path for that prefix.

```text
words: car, cat, dog
root -c- a -r*       (* marks end of word)
           -t*
     -d- o -g*
```

To look up a word of length L, start at the root and follow one edge per character. If an edge is missing, the word is absent. That is **O(L)**, depending on the word's length and not on how many words (n) are stored. A balanced tree of strings would be O(L log n) once string comparison is counted.

![trie for car, cat and dog](img/ds-trie.png)

Since all words with a given prefix sit in one subtree, a trie is best suited to **prefix search and autocomplete**: walk down the prefix in O(L), then collect every word below that node. It is not made for range sums, shortest paths or sorting integers. The price is memory, since each node may hold a table of child pointers.

```python
class Trie:
    def __init__(self):
        self.kids, self.end = {}, False
    def add(self, w):
        n = self
        for ch in w:
            n = n.kids.setdefault(ch, Trie())
        n.end = True
```

## Graph Representations

A **graph** has V vertices and E edges. You can store it two main ways. An **adjacency matrix** is a V x V grid where `m[u][v]` is 1 (or the weight) if an edge u to v exists. Its space is **O(V^2)** regardless of how many edges exist. An **adjacency list** keeps, for each vertex, a list of its actual neighbours. Its space is **O(V + E)**: V list heads plus E entries (2E for an undirected graph, since each edge is stored at both ends).

![graph and its adjacency list](img/ds-adjacency-list.png)

```python
# edges: 0-1, 0-2, 1-2
matrix = [[0,1,1],
          [1,0,1],
          [1,1,0]]
adj = {0: [1, 2], 1: [0, 2], 2: [0, 1]}
```

The two differ in speed too. To **check whether edge (u, v) exists**, the matrix answers in **O(1)** by reading `m[u][v]`. A list must scan u's neighbours, costing O(deg(u)), where **degree** means the number of neighbours. To **list all neighbours of u**, the list takes **O(deg(u))**, exactly the entries stored, while the matrix has to scan a whole row of V cells. Summed over all vertices, the list costs O(E) in total, which is why BFS and DFS on a list run in O(V + E).

A graph is **sparse** when E is much smaller than V^2 and **dense** when E is close to V^2. For a **sparse graph** (most real ones, such as road maps and social networks) the **adjacency list** is usually better: a matrix would waste V^2 space and slow neighbour scans. For a dense graph, or when you need constant-time edge checks, the matrix is reasonable.

| Operation | Matrix | List |
|---|---|---|
| Space | O(V^2) | O(V + E) |
| Edge (u,v)? | O(1) | O(deg(u)) |
| Neighbours of u | O(V) | O(deg(u)) |

## Union-Find

**Union-find** (disjoint set union) tracks a collection of non-overlapping sets. `find(x)` returns the representative (root) of x's set, and `union(a, b)` merges the sets of a and b. Each set is a tree stored in a `parent` array, where a root is its own parent. Two elements are in the same set exactly when their finds return the same root.

```python
parent = list(range(n))
def find(x):
    while parent[x] != x:
        x = parent[x]
    return x
def union(a, b):
    parent[find(a)] = find(b)
```

With no optimisations, a bad sequence of unions can build a long chain, so `find` may walk the whole chain: **O(n) worst case**. Two fixes change that. **Union by rank** (or size) attaches the shorter tree under the taller one, keeping trees shallow. **Path compression** makes every node visited during a `find` point directly at the root, flattening the tree for next time. With both, each operation costs **O(alpha(n))** amortised, where alpha is the **inverse Ackermann function**. It grows so slowly that it stays under 5 for any input that fits in the universe, so treat it as near constant.

```python
def find(x):
    if parent[x] != x:
        parent[x] = find(parent[x])   # path compression
    return parent[x]
```

Union-find is a natural fit for **connected components and cycle detection**. Process edges one by one: if the two endpoints already have the same root, the edge would close a cycle, otherwise union them. After all edges, the number of distinct roots is the number of components. It stores no weights and no ordering, so it cannot give weighted shortest paths with cycles, sorted iteration or prefix matching.

## Design Combinations

Many interview problems ask you to combine structures so each covers the other's weakness. The classic is an **LRU cache** (least recently used): fixed capacity, `get` and `put` both in O(1), and when full it evicts the entry that was used longest ago. A hash map alone cannot track recency order. A list alone cannot find a key quickly. Together they work: the **hash map** maps key to node for O(1) lookup, and a **doubly linked list** keeps nodes in recency order.

On every access, find the node through the map, unlink it from the doubly linked list in O(1) (this is why it must be doubly linked: you have the node but need its neighbours) and relink it at the front. To evict, remove the node at the tail and delete its key from the map. Both are O(1). Pairing a sorted array with a tree, a heap with a stack, or a trie with a queue does not give this.

![LRU cache: map plus doubly linked list](img/ds-lru-cache.png)

```text
map:  key -> node
list: head <-> A <-> B <-> C <-> tail
get(B): map finds B, unlink it, move to front: B <-> A <-> C
full:   drop C (the least recently used), delete C from map
```

The same thinking applies across the earlier sections: a stack for matching and undo, a queue for waves and breadth-first search, a heap when you repeatedly need the extreme, a hash map for lookup by key, a trie for prefixes, and union-find for merging groups. Pick the structure whose cheap operations match what your loop does most.

## Specialised Structures

A **B-tree** is a balanced search tree where each node holds many keys (often hundreds) and has many children. Databases favour it because disk reads dominate cost, and a node is sized to fill one disk page. **High fanout** makes the tree very shallow, with height about log base fanout of n, and each level costs one disk read. A billion keys with fanout 500 need only about 4 levels, so a lookup is a handful of disk reads. A binary tree would need about 30.

A **segment tree** answers range queries (sum, min, max over indices l to r) with updates. It is a tree in which each node stores the answer for a segment of the array, and the root covers everything. Any query range splits into **O(log n)** precomputed nodes, so a range query is O(log n), and an update is O(log n) too. A static prefix-sum array gives O(1) queries, but cannot handle updates cheaply.

A **Fenwick tree** (binary indexed tree) is a compact array that supports **prefix-sum query and point update, both O(log n)**. Index i stores the sum of a block whose length is the lowest set bit of i. A query hops down by clearing the lowest set bit, and an update hops up by adding it, each taking about log n steps.

```python
def update(i, d):          # 1-based
    while i <= n:
        tree[i] += d
        i += i & -i        # add the lowest set bit
def query(i):              # sum of first i items
    s = 0
    while i > 0:
        s += tree[i]
        i -= i & -i        # clear the lowest set bit
    return s
```

A **Bloom filter** is a bit array with several hash functions. To add an item, set the bit at each hash position. To test an item, check that all its bits are set. Because bits are only ever set, an inserted item always has its bits on, so a Bloom filter has **no false negatives**. But other items can set the same bits by chance, so it can report an item as present when it never was: **false positives only**. It uses very little memory, which suits quick "definitely not present" checks before an expensive lookup.

A **skip list** is a sorted linked list with extra express lanes. Each node is promoted to higher levels at random (like coin flips), so upper levels skip over many nodes. A search starts on the top lane, moves right while the next key is not too big, and drops down a level otherwise. This behaves like a balanced tree, with **expected O(log n)** search. The worst case is O(n) but astronomically unlikely, and the structure is simpler than a red-black tree, which is why some databases and concurrent maps use it.
