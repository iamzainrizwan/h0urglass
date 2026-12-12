# Java for Interviews

Java questions in interviews and online assessments mostly test whether you know what the machine is doing underneath: where values live, what a variable really holds, and how the standard collections are built. This note explains those mechanics first and then gives the numbers (sizes, thresholds, Big-O costs) that fall out of them. Java source is compiled to **bytecode**, and the **JVM** (Java Virtual Machine) runs that bytecode, manages memory and cleans up after you. Almost every fact below is a consequence of how the JVM lays out memory.

## Stack, heap and references

The JVM gives every thread its own **stack**. Each method call pushes a **frame** onto it holding that call's local variables and parameters, and the frame is popped when the method returns. Objects do not live there. Every object created with `new` lives on the **heap**, one big shared region of memory that the garbage collector manages. So the short answer is: locals on the stack, objects on the heap.

Primitives (`int`, `double`, `boolean`, `char` and so on) are stored directly in the local variable slot. For anything else the local variable holds a **reference**, which is effectively the address of an object on the heap. The variable is a small arrow, not the object itself.

```java
int n = 5;
String s = new String("hi");
List<Integer> xs = new ArrayList<>();
```

![stack frame holding n and two references into the heap](img/java-stack-heap.png)

Because variables hold references, copying a variable copies the arrow, not the object. After `List<Integer> ys = xs;` both variables point at the same list, and a change made through one is visible through the other. This is called **aliasing**.

This explains how Java passes arguments. Java is always **pass by value**: the method receives a copy of whatever the variable holds. For a primitive that is the number. For an object it is a copy of the reference. The two copies point at the same object, so the method can mutate the object and the caller sees it, but if the method reassigns its own parameter, only its own copy of the arrow moves.

```java
void f(List<Integer> p) {
    p.add(1);          // caller sees this
    p = new ArrayList<>();  // caller does not
}
```

That is why "Java passes objects by reference" is wrong. Nothing in Java lets a method repoint the caller's variable. A reference that points at nothing is `null`, and using it (calling a method on it) throws a **NullPointerException**.

## Strings and the pool

A `String` is an object, and it is **immutable**: once created, its characters can never change. Methods like `toUpperCase()` or `concat()` return a new String and leave the original alone. Immutability is a design choice with three payoffs. Strings can be shared freely between threads without locks. They make safe map keys, because the content (and so the hash) can never change while the key sits in a table. And the JVM can cache a String's `hashCode` after computing it once, and reuse identical literals. It is not a speed trick, and `char[]` being final is not the reason.

That reuse is the **string pool** (also called interning): a table of unique String objects the JVM keeps on the heap. Every string literal in your code goes through it. Two identical literals give you the same object, not two copies.

```java
String a = "hi";
String b = "hi";
String c = new String("hi");
```

![a and b point at one pooled object, c at a separate one](img/java-string-pool.png)

Here `a` and `b` hold the same reference, because the literal `"hi"` was pooled once. The `new` keyword always forces a fresh object on the heap, so `c` points somewhere else even though its characters are identical. You can force a string into the pool with `intern()`, which returns the pooled copy.

### Building strings

Immutability has a cost. Writing `s += x` cannot modify `s`, so it allocates a new String and copies every character of the old one plus the new part. In a loop that runs n times, the copies are 1 + 2 + 3 + ... + n characters, which is **O(n^2)** overall.

```java
String s = "";
for (int i = 0; i < n; i++) {
    s += "x";    // copies the whole string
}
```

A **StringBuilder** keeps a resizable character array and appends in place, so the same loop is O(n) overall (amortised, like any dynamic array). **StringBuffer** is the older twin of StringBuilder with the same methods, except every method is **synchronized** (locked for thread safety). That makes it slower, and it is rarely what you want. Use StringBuilder unless several threads share the builder.

## Equality and boxing

The operator `==` on two object references compares **reference identity**: are these the same object? It does not look at fields or content. The method `equals()` is the one that asks for logical equality, and classes like String, Integer and List override it to compare content. Class `Object` supplies a default `equals()` that is just `==`, so your own classes need to override it.

```java
String a = "hi";
new String("hi") == a       // false
new String("hi").equals(a)  // true
```

The first line is false because `new` made a fresh heap object, as described above. Interview traps usually come from `==` on objects. Compare objects with `equals()`.

Java has a primitive for each basic type and a matching wrapper class: `int` and `Integer`, `char` and `Character`, `boolean` and `Boolean`. Generics only work on objects, so a `List<Integer>` holds wrapper objects, not ints. The compiler converts between them silently. **Autoboxing** wraps a primitive into the wrapper (`Integer x = 5;` calls `Integer.valueOf(5)`), and **unboxing** unwraps it (`int y = x;` calls `x.intValue()`).

Boxing creates objects, which is slow, so `Integer.valueOf` keeps an **Integer cache**: one shared object for each value from **-128 to 127**. Autoboxing a value in that range returns the same cached object every time. Outside it, usually a new object is made each time.

```java
Integer a = 127, b = 127;
a == b      // true: same cached object
Integer c = 128, d = 128;
c == d      // false: two separate objects
c.equals(d) // true
```

So `==` on boxed Integers gives true for 127 and false for 128, a classic trap. Always use `equals()` for wrapper objects.

The other boxing trap is unboxing `null`. A wrapper variable can be null, but an int cannot. If you unbox a null Integer, the compiler's hidden `intValue()` call is made on null, and you get a **NullPointerException**. It typically hides in `int v = map.get(key);` when the key is missing, because `Map.get` returns null for absent keys.

## The collections family

The **Java Collections Framework** is a set of interfaces plus several implementations behind each. You code against the interface (`List`, `Set`, `Map`, `Queue`) and pick the implementation by the costs you need. `Collection` is the root for groups of elements; `Map` is separate because it stores key-value pairs.

![collection and map interfaces with their classes](img/java-collections.png)

The interface says what you can do, and the class says how it is built. The rest of this note is about the build, because the build gives the cost.

| Class | Built from | Order |
|---|---|---|
| ArrayList | Object[] | index |
| LinkedList | doubly linked nodes | index |
| HashMap, HashSet | hash table | none |
| LinkedHashMap | hash table + list | insertion |
| TreeMap, TreeSet | red-black tree | sorted |
| PriorityQueue | binary heap | heap only |

## ArrayList and LinkedList

An **ArrayList** is a thin wrapper around a resizable `Object[]`. Index access `get(i)` is a direct offset into the array, so it is **O(1)**, just like a plain array. Adding at the end is amortised O(1); inserting or removing in the middle shifts elements, so it is O(n).

When the backing array is full, ArrayList allocates a bigger one and copies the old contents across. In OpenJDK the new capacity is `oldCapacity + (oldCapacity >> 1)`, which is a **1.5x growth** factor. Other languages choose differently (2x is common), so do not carry the number across.

```java
List<Integer> xs = new ArrayList<>();
// no-arg: shared empty array, capacity 0
xs.add(7);
// first add allocates Object[10]
```

A no-argument constructor does not allocate anything up front. It points at a shared empty array and only allocates a **default capacity of 10** the first time you add. After 10 elements the array grows to 15, then 22, and so on. (The 16 you may remember belongs to HashMap.) If you know the size, `new ArrayList<>(n)` avoids repeated copying.

A **LinkedList** is a **doubly linked list**: each element sits in its own node object holding the value plus `next` and `prev` references. There is no array, so no offset arithmetic. To reach element i, `get(i)` must follow pointers from the head or the tail, whichever is nearer, one node at a time. On average that is about n/4 steps, which is still **O(n)**. Insertion at a known node or at either end is O(1), because it only rewires pointers, but finding the position costs O(n) anyway. In practice ArrayList wins almost everywhere, as nodes are scattered over the heap and cost extra memory.

| Operation | ArrayList | LinkedList |
|---|---|---|
| get(i) | O(1) | O(n) |
| add at end | O(1) amortised | O(1) |
| insert in middle | O(n) | O(n) to find |
| memory per item | low | node overhead |

## Inside HashMap

A **HashMap** stores key-value pairs in a **hash table**: an array of **buckets**. To place a key, Java calls `key.hashCode()`, mixes the bits a little, and reduces the result to an index into the array. The default table has **16 buckets**. The size is always a **power of two**, which lets Java compute the index with a cheap bit mask, `hash & (n - 1)`, instead of a modulo.

```java
Map<String, Integer> m = new HashMap<>();
m.put("ann", 1);   // index = hash & 15
m.get("ann");      // same index, then equals()
```

Two different keys can land in the same bucket; this is a **collision**. Each bucket holds a **chain** (a linked list) of entries. A lookup goes to the bucket, then walks the chain calling `equals()` until one matches. With a good hash function the chains stay short, so `get` and `put` are O(1) on average. (The hash table must also resize: once it passes a **load factor** of 0.75 it doubles the bucket count and redistributes entries.)

![buckets 0 to 3 with a chain of two entries in bucket 1](img/java-hashmap.png)

In the worst case, a bad hash function puts everything in one bucket and the chain becomes a slow O(n) walk. Since Java 8, HashMap defends against that. When a single chain reaches **8 nodes**, and the table already has at least **64 buckets**, the bucket is converted from a linked list into a balanced **tree bin**, giving O(log n) worst-case lookups. If the table is smaller than 64, HashMap resizes instead, since more buckets will probably spread the keys. When removals shrink a tree bin to **6 nodes**, it turns back into a list. The thresholds differ (8 up, 6 down) on purpose: if both were 8, a bin hovering around that size would flip back and forth on repeated adds and removes.

Special cases. HashMap allows **one null key** (it is given hash 0 and goes in bucket 0) and any number of null values. `Hashtable` and `ConcurrentHashMap` reject nulls. HashMap is also **not thread-safe**: it has no locking, so two threads writing at once can lose updates or corrupt the table. Use `ConcurrentHashMap`, or wrap it with `Collections.synchronizedMap`. Adding tree bins in Java 8 did nothing for thread safety.

## The hashCode contract

HashMap trusts the objects you give it. Two methods, `hashCode()` and `equals()`, must agree, and the rule is called the **hashCode contract**. If `a.equals(b)` is true, then `a.hashCode() == b.hashCode()` must also be true. The reverse does not hold: two unequal objects may share a hash code, which is simply a collision and is allowed.

Now see what breaks if you override `equals()` but forget `hashCode()`. The inherited `Object.hashCode()` is typically derived from the object's identity, so two objects you consider equal will report different hashes.

```java
class P {
    int x;
    P(int x) { this.x = x; }
    public boolean equals(Object o) {
        return o instanceof P p && p.x == x;
    }   // no hashCode override!
}
Set<P> s = new HashSet<>();
s.add(new P(1));
s.contains(new P(1));   // likely false
```

The two `P(1)` objects are equal, but their different hashes send them to different buckets. `contains` looks in the second object's bucket, never reaches the first one, and misses an entry that `equals()` says matches. So a broken contract makes HashMap and HashSet lookups fail, silently, with no compile error. Always override the two together, using the same fields in both (`Objects.hash(x)` is the easy way). Also keep keys effectively immutable: if a key's fields change after insertion, its hash changes and the entry is lost in the wrong bucket.

## Sets and ordered maps

A **HashSet** is a thin wrapper around a HashMap. Each element you add becomes a key in an internal HashMap, with a shared dummy object as the value. So a HashSet inherits everything above: O(1) average add and contains, no defined order, and the same reliance on `hashCode` and `equals`.

A **LinkedHashMap** is a HashMap with a doubly linked list threaded through its entries. Lookups are still hash lookups, but iteration follows the list, so it gives **insertion order**. It can instead be configured for **access order**, where each `get` moves the entry to the end. Override `removeEldestEntry` and you have an LRU cache in a few lines.

A **TreeMap** is built on a **red-black tree**, a self-balancing binary search tree. Balancing keeps the height at about log n, so `get`, `put` and `remove` are all **O(log n)**. Because it is a search tree, iteration visits keys in **sorted order**, by their natural ordering (`Comparable`) or by a `Comparator` you supply. It also offers things a hash table cannot, like `firstKey()`, `floorKey(k)` and range views. Keys must be comparable with each other, and two keys count as the same if the comparison returns 0. `TreeSet` is to TreeMap what HashSet is to HashMap.

| Map | Lookup | Iteration order |
|---|---|---|
| HashMap | O(1) average | arbitrary |
| LinkedHashMap | O(1) average | insertion |
| TreeMap | O(log n) | sorted by key |

Choose HashMap by default, LinkedHashMap when order matters, and TreeMap when you need sorted keys or nearest-key queries.

## PriorityQueue

A **PriorityQueue** always hands you the most important element first, whatever order things went in. It is built on a **binary heap**: a complete binary tree stored in a plain array, where every parent is less than or equal to its children. Element i has its children at 2i+1 and 2i+2, so no node objects are needed.

![binary heap drawn as a tree and as an array](img/java-heap-array.png)

The smallest element is always at index 0. `peek()` just reads it: **O(1)**. `offer(x)` adds at the end and sifts it up past larger parents, and `poll()` removes the root, moves the last element to the top and sifts it down. Each walks one root-to-leaf path, so both are **O(log n)**.

By default the head is the smallest element by natural ordering, so it is a **min-heap**. For a max-heap pass a comparator, such as `new PriorityQueue<>(Collections.reverseOrder())`. It is not FIFO: insertion order is irrelevant.

The heap only guarantees that each parent is at most its children, not that siblings or whole levels are sorted. So iterating a PriorityQueue, or printing it, walks the array in **heap order**, which looks partly shuffled. Only repeated `poll()` returns elements fully sorted.

`remove(Object)` is a trap. A heap has no way to search by value, so Java scans the array linearly with `equals()` to find the element (O(n)), and then removes it and re-heapifies (O(log n)). The scan dominates, so it is **O(n)**.

## Exceptions

An **exception** is an object describing something that went wrong, thrown up the call stack until a `catch` block handles it. Every throwable descends from `Throwable`, which splits into `Error` and `Exception`.

![Throwable splits into Error and Exception, with checked and unchecked branches](img/java-exceptions.png)

A **checked exception** is any `Exception` that is not a `RuntimeException`. The compiler forces you to either catch it or declare it with `throws`. Typical ones are `IOException` (and its child `FileNotFoundException`), `SQLException` and `InterruptedException`. An **unchecked exception** is a `RuntimeException` or an `Error`, and the compiler does not check them. `NullPointerException`, `IllegalArgumentException`, `IllegalStateException` and `ArithmeticException` all extend RuntimeException, so they are unchecked.

`Error` is for serious JVM-level failures, such as `OutOfMemoryError` (a `VirtualMachineError`) or `StackOverflowError`. It extends Error, not Exception, so an ordinary `catch (Exception e)` does not catch it, and you generally should not try to.

The **finally** block runs whatever happens in the `try`: normal completion, a `return`, a `break` or a thrown exception. It is skipped only if the JVM stops (`System.exit`), crashes, or the thread is killed. It runs even after a `return` in the try; and a `return` inside finally would replace the try's return value, which is why you avoid it.

```java
try {
    return 1;
} finally {
    System.out.println("still runs");
}
```

Closing files and connections by hand in `finally` is error-prone, so Java 7 added **try-with-resources**. The resource is declared in parentheses, and Java closes it automatically, even if an exception occurs. The type must implement **AutoCloseable** (which `Closeable` extends), because the compiler calls its `close()` method. With several resources they close in the reverse order of declaration.

```java
try (var in = new FileReader(path);
     var out = new FileWriter(dst)) {
    // use in and out
}   // out closed first, then in
```

## Garbage collection

Java has no `free`. The **garbage collector** (GC) finds objects the program can no longer use and reclaims their memory. The test is **reachability**, not age or size. The collector starts from the **GC roots**: local variables and parameters on every thread's stack, static fields, and a few JVM internals. It follows every reference from them and marks what it can reach. Everything else is **unreachable**, so no code could ever touch it, and it is freed.

This is why setting up a cycle does not leak: two objects that only point at each other, with nothing from a root pointing at either, are both unreachable and both collected. It is also why a long-lived object that you forgot to drop (say, an entry in a static map) is a **memory leak** in Java: it is still reachable, so it stays.

Collectors exploit the **weak generational hypothesis**: most objects die young. Temporary strings, iterators and loop objects are dropped almost immediately. So the heap is split into a **young generation**, collected often and cheaply because most of it is garbage, and an **old generation** for survivors, collected rarely. An object that survives several young collections is promoted to the old generation.

The collector implementation can be chosen. **G1** (Garbage-First) became the default in Java 9, replacing the Parallel collector. It splits the heap into regions and collects the ones with the most garbage first, keeping pauses short. CMS, an older low-pause collector, was deprecated in Java 9 and removed in Java 14. Serial is a simple single-threaded collector for small programs.

## final and inheritance

The keyword **final** means different things in three places. On a variable, it means the variable cannot be **reassigned** after it is set. For a reference this does not make the object immutable: `final List<Integer> xs = new ArrayList<>();` forbids `xs = ...` but `xs.add(1)` is fine, because the arrow is fixed while the object it points to can change. On a method, final means it cannot be **overridden** in a subclass (it can still be inherited and overloaded). On a class, final means it cannot be **extended**; `String` is final.

Java has **single inheritance** for classes: a class can `extend` exactly one class but `implement` any number of interfaces. This avoids the diamond problem, where two parents each carry their own copy of a field or method and the child cannot tell which to inherit.

```java
class Dog extends Animal
        implements Runnable, Comparable<Dog> {
    // one parent class, many interfaces
}
```

An **interface** was originally only method signatures plus constants. Since Java 8 it can also have **default methods** (with a body) and static methods. The reason was compatibility: adding a method to an old interface like `Collection` would have broken every existing implementer, but a default method gives them an implementation for free.

So when would you pick an **abstract class** instead of an interface? Because it can hold **instance state** (fields) and have constructors, which an interface cannot. An abstract class has some methods that are left unimplemented and cannot be instantiated directly; neither can an interface. A class gets one abstract parent but many interfaces, so use the interface for a capability and the abstract class for a shared base with data.

## Generics and erasure

**Generics** let a class take type parameters, like `List<String>`, so the compiler can check element types and you avoid casting. But the JVM never sees them: through **type erasure**, the compiler checks the types, then removes the parameters, replacing `T` with `Object` (or its bound) and inserting casts where values are read. At runtime `List<String>` and `List<Integer>` are the same class, `List`. (The casts are cheap; the point is that the type information is gone.)

Erasure causes the restrictions you see in practice. You cannot write `new T[10]`, because an array must know its element type at runtime to check every store (`ArrayStoreException`), and erased `T` has no runtime type. The workaround is `(T[]) new Object[10]` with an unchecked cast, or use a `List<T>`. You also cannot do `x instanceof List<String>` or create a `new T()`. By contrast `List<String>`, `Map<String, List<Integer>>` and a `Comparator<? super Integer>` parameter are all fine.

Generics are **invariant**: `List<String>` is not a subtype of `List<Object>`, even though `String` is a subtype of `Object`. If it were allowed, you could write this:

```java
List<String> ss = new ArrayList<>();
List<Object> os = ss;   // illegal
os.add(42);             // would corrupt ss
```

Arrays are the opposite (covariant, checked at runtime), which is why generic arrays are banned. Wildcards fix the read-only case: a `List<? extends Object>` accepts a `List<String>`, and you can read from it but not add. The mnemonic is PECS: producer extends, consumer super.

## Sorting and iteration

`Arrays.sort` picks the algorithm by element type. For primitive arrays like `int[]` it uses **dual-pivot quicksort**, which is fast in practice and not stable. Stability (equal elements keep their original order) cannot be observed for primitives, because equal ints are indistinguishable. For object arrays and for `Collections.sort` / `List.sort`, it uses **TimSort**, a stable merge-sort hybrid that is fast on partly sorted data, because stability matters when you sort objects by one field and want ties to keep earlier order.

A classic bug is removing from a list while looping over it with for-each.

```java
for (Integer x : xs) {
    if (x == 2) xs.remove(x);   // boom
}
```

The enhanced for loop is sugar for an **Iterator**. Collections like ArrayList keep a counter, `modCount`, which increases on every structural change (add or remove). The iterator records the value when created and checks it on each `next()`. A mismatch means the list changed behind its back, so it **fails fast** by throwing **ConcurrentModificationException**, not IndexOutOfBounds. The fixes are to call `iterator.remove()` (which updates the iterator's copy), use `xs.removeIf(...)`, or collect items and remove after the loop.

## Threads and volatile

Each thread may keep copies of variables in CPU registers and caches. Without a rule, one thread's write to a shared variable may never be seen by another thread, and the compiler or CPU may reorder instructions. The keyword **volatile** fixes both: a write to a volatile field is made visible to every thread reading it afterwards, and reads and writes around it are not reordered across it. That is a guarantee of **visibility**.

It is not **atomicity**. `count++` is three steps: read, add one, write back. Two threads can both read 5 and both write 6, losing an update, and marking `count` volatile does not stop that. For compound actions you need a lock (`synchronized`, which gives mutual exclusion) or an atomic class such as `AtomicInteger`, whose `incrementAndGet()` does the read-modify-write as one indivisible step.

```java
volatile boolean done;      // fine: single write
volatile int count;         // count++ still unsafe
AtomicInteger hits = new AtomicInteger();
hits.incrementAndGet();     // safe
```

A volatile flag is the standard use: one thread sets `done = true` and another loop checks it, with no lock needed because there is only a single plain write.

## Records and versions

A **record** is a compact way to declare an immutable data class. `record Point(int x, int y) {}` makes a final class with private final fields, a constructor, accessor methods `x()` and `y()`, and generated `equals`, `hashCode` and `toString`. That removes the boilerplate behind most of the hashCode-contract mistakes above. Records were previewed in Java 14 and 15 and became a standard feature in **Java 16**.

Version facts that come up, collected in one place:

| Feature | Java version |
|---|---|
| Interface default methods | 8 |
| Tree bins in HashMap | 8 |
| G1 becomes default GC | 9 |
| CMS removed | 14 |
| Records finalised | 16 |

Java 8 is the baseline most code targets. Later changes (such as `var` in Java 10) are conveniences and do not change the memory model described here.
