# C++

## Stack, heap and new

C++ has no garbage collector. Every object lives somewhere and someone has to decide when it dies. There are two main places. The **stack** holds local variables and is freed automatically when the function returns. The **heap** holds objects you allocate by hand, and they live until you free them.

```cpp
void f() {
    int x = 5;          // stack
    int* p = new int(7); // heap
    delete p;           // you free it
}
```

The operator **new** allocates heap memory and then runs the object's constructor, returning a correctly typed pointer. `delete` runs the destructor and then frees the memory. This is the key difference from C's **malloc**, which only hands back raw bytes as a `void*` and runs no constructor. malloc pairs with `free`, never with `delete`.

Forget the `delete` and you get a leak. Do it twice and you get undefined behaviour. Most of modern C++ is about not writing `delete` yourself.

![stack and heap with ownership](img/cpp-memory.png)

## Pointers and references

A **pointer** is a variable holding a memory address. It can be null, it can be changed to point somewhere else, and you can do arithmetic on it. You write `*p` to follow it and `&x` to take an address.

A **reference** is a second name for an existing object. It must be bound when it is created, and it always refers to that same object. So a reference **cannot be null** and cannot be reseated. Assigning to a reference assigns to the object it names, it does not rebind it.

```cpp
int a = 1, b = 2;
int* p = &a;
p = &b;       // fine: pointer moves
int& r = a;
r = b;        // a is now 2, r still is a
```

Neither needs `delete` by itself. A reference does not own anything, and a raw pointer is just an address. Use references for function parameters that must exist, and pointers when "no object" is a valid answer.

![pointer versus reference](img/cpp-ref.png)

## Dangling pointers

A **dangling pointer** still holds an address, but the object at that address is gone. It was freed, or it was a local variable whose function has returned. Using it is undefined behaviour: it may crash, read garbage, or appear to work.

```cpp
int* bad() {
    int x = 3;
    return &x;   // x dies here
}
int* p = new int(1);
delete p;
*p = 2;          // p dangles
```

A **null pointer** is not dangling. It is a deliberate "points at nothing" value that you can test with `if (p)`. A dangling pointer cannot be told apart from a good one, which is why it is dangerous. Setting a pointer to `nullptr` after deleting is a cheap defence, and owning types such as smart pointers remove most of the problem.

## const correctness

**const** says something must not change, and the compiler enforces it. The tricky part is that with pointers there are two things that can be const: the pointer and the thing it points at. Read the declaration right to left.

```cpp
const int* p;   // pointer to const int
int* const q;   // const pointer to int
```

`const int* p` means you cannot change `*p`, but `p` may point elsewhere. `int* const q` means `q` can never point elsewhere, but `*q` can be changed. So the answer to "pointee const vs pointer const" is the first and second line in that order.

A **const member function** is declared with `const` after the parameter list. It promises not to modify the object's state: it cannot change ordinary members (unless they are marked `mutable`). It is also the only kind of method you may call on a const object.

```cpp
struct Box {
    int w;
    int width() const { return w; }
};
```

Do not confuse this with `constexpr`, which means "can be evaluated at compile time". A const method is not compile-time and is not necessarily inline.

## RAII

**RAII** stands for Resource Acquisition Is Initialisation, and the useful reading is that a resource's lifetime is tied to an object's lifetime. The constructor acquires the resource (memory, a file, a lock) and the destructor releases it. C++ guarantees the destructor runs when an object leaves scope, including when an exception unwinds the stack.

```cpp
{
    std::lock_guard<std::mutex> g(m);
    work();      // may throw
}   // g's destructor unlocks, always
```

Compare Java's try/finally: there you must remember to write the cleanup. With **RAII** the cleanup is part of the type, so you cannot forget it. Containers like `std::vector`, `std::string` and the smart pointers are all RAII types: they free their memory in their destructors.

## Smart pointers

Smart pointers are RAII wrappers around a heap pointer. They live in `<memory>`.

### unique_ptr

**unique_ptr** is the sole owner of its object. When it is destroyed, it deletes the object. It cannot be copied, because two owners would both try to delete. You can hand over ownership with `std::move`.

```cpp
auto a = std::make_unique<int>(5);
// auto b = a;           // error: no copy
auto b = std::move(a);   // ok, a is now null
```

This costs nothing extra at runtime and should be your default.

### shared_ptr

**shared_ptr** allows several owners. It keeps a control block holding a count of owners, so it works by **reference counting**. Copying increments the count, destroying a copy decrements it, and the object is deleted when the count reaches zero. This is not tracing garbage collection like Java's: nothing scans the heap.

```cpp
auto s = std::make_shared<int>(5);
auto t = s;    // count is 2
```

### weak_ptr

Reference counting has a flaw. If A holds a shared_ptr to B and B holds one back to A, neither count ever reaches zero, so both leak. A **weak_ptr** observes an object without owning it and does not add to the count. Making one of the two links a weak_ptr **breaks the cycle**. To use it, call `lock()`, which gives a shared_ptr or null if the object has gone.

## Copy and move

Copying duplicates an object's data. For a `std::vector` of a million ints, that means allocating and copying a million ints. Often the source is about to die anyway (a temporary, or a returned local), so copying is wasted effort.

**Move semantics** let the new object steal the internals instead: it takes the source's buffer pointer and leaves the source empty. Resources are transferred, not duplicated. After a move the source is **valid but unspecified**. That means you may destroy it or assign to it, but should not rely on what it contains.

```cpp
std::string a = "hello";
std::string b = std::move(a);
// b is "hello"; a is valid but unspecified
```

A move does not free the source and does not keep both copies. Moving is usually cheaper, but not "always": for a plain `int` a move is just a copy.

### What std::move does

Despite the name, `std::move` moves nothing. It is a cast to an **rvalue reference** (`T&&`), which says "this object may be pillaged". That cast makes overload resolution pick the move constructor or move assignment instead of the copy ones. The moving is done by those functions, not by `std::move`.

## Rule of five

If your class owns a resource, the compiler's default copy would copy the pointer, leaving two objects that both delete it. So you write the special functions yourself. The **rule of five** says that if you define any one of these, you should probably define all five:

1. destructor
2. copy constructor
3. copy assignment
4. move constructor
5. move assignment

The reasoning is that needing a custom destructor means you own a resource, and owning a resource means the default copy and move are wrong. The five are not about constructors for different argument counts, nor virtual functions. The best outcome is the **rule of zero**: hold everything in RAII members such as vector and unique_ptr and write none of them.

## vector and reallocation

**std::vector** is a dynamic array: one contiguous heap buffer with a `size()` (elements in use) and a `capacity()` (slots allocated). Like ArrayList in Java, when `push_back` finds the buffer full it allocates a bigger one, usually double, moves every element across and frees the old buffer.

That copy costs O(n), but it happens rarely, because the capacity doubles each time. Averaged over many pushes, each `push_back` is **amortised O(1)**.

![vector growing by reallocation](img/cpp-vector.png)

### reserve

If you know roughly how many elements are coming, call **reserve**(n). It allocates the capacity up front, so later pushes do not reallocate and copy. It does not change `size()`. `resize(n)` is the call that changes size and fills with zeros.

### Iterator invalidation

Reallocation moves the elements to a new buffer. Any iterator, pointer or reference into the old buffer now **dangles**: it is invalidated. Never hold one across a `push_back`. Keep an index instead, or `reserve` first so no reallocation happens.

```cpp
std::vector<int> v = {1, 2, 3};
int* p = &v[0];
v.push_back(4);   // may reallocate
*p;               // possibly dangling
```

## map and unordered_map

Both store key-value pairs. **std::map** is a balanced binary tree (a red-black tree). Keys stay sorted, and lookup, insert and erase are O(log n). **std::unordered_map** is a hash table. Keys are in no useful order, and operations are O(1) on average but O(n) in the worst case when many keys collide.

| | map | unordered_map |
|---|---|---|
| structure | red-black tree | hash table |
| order | sorted | none |
| lookup | O(log n) | O(1) average |

Choose `map` when you need sorted iteration or range queries, and `unordered_map` when you just need fast lookup.

## Virtual functions

Inheritance lets a base class pointer refer to a derived object. A normal method call is fixed at compile time from the pointer's static type. Mark a method **virtual** and the call is resolved at run time instead, which is dynamic dispatch.

Each class with virtual functions has a **vtable**: a table of function pointers. Each object carries a hidden **vptr** pointing to its class's vtable. A virtual call follows the vptr, indexes the table, and jumps to the right override. So it is resolved at runtime via the vtable, not at compile, link or load time.

```cpp
struct Shape {
    virtual double area() const = 0;
    virtual ~Shape() = default;
};
struct Sq : Shape {
    double s;
    double area() const override { return s*s; }
};
```

![vtable dispatch](img/cpp-vtable.png)

### Pure virtual

A function declared with **= 0** is a pure virtual function: it has no body in the base and derived classes must supply one. A class with one is abstract and cannot be instantiated. Do not mix up the other two: `= delete` removes a function, and `= default` asks the compiler to generate it.

### Virtual destructors

If you `delete` a derived object through a base pointer and the base destructor is not virtual, the call is not dispatched. That is undefined behaviour: the derived destructor is skipped, so the derived part is typically leaked. A **virtual destructor** makes the delete dispatch correctly, so it is safe to delete through a base pointer. Any class meant to be a base should have one.

## Object slicing

**Slicing** happens when you copy a derived object into a base object by value. The base has room only for base members, so the derived members are cut off. The vptr is also set for the base, so virtual calls on the copy run the base version.

```cpp
struct A { int x; virtual void f(); };
struct B : A { int y; void f() override; };
B b;
A a = b;     // sliced: y is lost
A& r = b;    // fine: still a B
```

Casting a pointer to a base type does not slice, and neither does splitting a vector or taking a substring. To keep polymorphism, pass and store by pointer or reference, for example `std::vector<std::unique_ptr<A>>`.
