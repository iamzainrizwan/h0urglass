# Systems for interviews

## Processes and threads

A **process** is a running program together with everything the operating system gives it: its own **address space** (the range of memory addresses it can see), open files, and at least one flow of execution. Two processes cannot read each other's memory by default. The OS enforces that, which is why a crashing browser tab (its own process) does not take down your editor.

A **thread** is one flow of execution inside a process. A process starts with one thread and can create more. Every thread in a process shares the same address space, so they see the same **heap** (memory from `malloc` or `new`), the same global variables and the same code. That sharing is the whole point: threads can pass data by just reading and writing the same variables, with no copying.

What a thread cannot share is its **stack**. The stack holds local variables, function arguments and the return address of every active call. If two threads shared one stack, one thread returning from a function would wreck the other's call chain. So each thread gets its own stack, and its own set of CPU registers (including the program counter, which says which instruction it is on).

![process memory layout and threads](img/sys-threads.png)

Why does this matter? Creating a thread is cheaper than creating a process (no new address space to build), and switching between threads is cheaper too. The price is that shared memory needs care: two threads writing the same variable can corrupt it, which the later sections cover.

| Thing | Process | Thread |
|---|---|---|
| Address space | own | shared with its process |
| Heap and globals | own | shared |
| Stack and registers | own | own |
| Cost to create | high | lower |

On Unix, a new process is made with **fork()**. It duplicates the calling process: the child gets a copy of the parent's memory, and the call returns twice. In the parent it returns the child's process id; in the child it returns 0. Both then carry on from the same line.

```c
pid_t pid = fork();
if (pid == 0) {
    // child: runs this branch
    execvp("ls", args);   // replace this process with a new program
} else {
    // parent: pid is the child's id
    waitpid(pid, NULL, 0);
}
```

Note that fork() only copies the process. It does not load a new program. That is the job of **exec()**, which throws away the current program image and loads a new binary into the same process. Shells run commands by fork then exec. Fork does not create a thread, and it does not kill anything.

## Scheduling and context switches

A CPU core runs one thread at a time, but you have hundreds of threads. The **scheduler** is the part of the OS that decides which ready thread runs next, and for how long. With a short **time slice** (a few milliseconds), it swaps threads fast enough that everything looks simultaneous.

Swapping from one thread to another is a **context switch**. The OS must save the running thread's state (registers and program counter) into a record, then load the saved state of the next thread. If the next thread belongs to a different process, it must also switch the address space.

The direct cost is small, saving and loading a few dozen registers. The bigger cost is indirect. The CPU **cache** was full of the old thread's data, and the **TLB** (covered later) held its address translations. The new thread finds both cold, so its first memory accesses are slow until they warm up. That is why a context switch cost is described as saving registers plus losing cache warmth. Nothing is rebooted, recompiled or written out to disk.

This is also why running ten thousand threads for ten thousand tiny jobs is a bad idea: the machine spends real time just switching.

Scheduling policies pick who goes next. Many use **priorities**: a higher priority thread runs first. That creates a danger called **starvation**. A low priority thread is ready to run but keeps getting passed over because higher priority threads always arrive first, so it never gets the CPU. Starvation is not deadlock: in a starvation the rest of the system carries on happily, and only the unlucky thread waits. A common fix is **aging**, where a thread's priority rises the longer it waits.

## Race conditions and locks

Suppose two threads each run `counter = counter + 1` on a shared counter that starts at 0. That one line is really three steps: read the value, add one, write it back. If both threads read 0 before either writes, both write 1, and one increment is lost. The final answer is 1, not 2.

```text
thread A: read counter (0)
thread B: read counter (0)
thread A: write 1
thread B: write 1      -> counter is 1, expected 2
```

This is a **race condition**: the outcome depends on the unsynchronised timing of threads touching shared data. Run it again and the interleaving may differ, so the bug appears and vanishes at random, which makes races nasty to debug. A race is not a performance trick and not the same as a deadlock, where threads stop forever.

The fix is to make the read-add-write a **critical section**: a stretch of code only one thread may be inside at a time. The usual tool is a **mutex** (mutual exclusion lock). A thread calls lock before entering and unlock after leaving. If another thread already holds the lock, the caller waits.

```java
lock.lock();
try {
    counter = counter + 1;   // only one thread at a time here
} finally {
    lock.unlock();
}
```

A **semaphore** is related but different. It holds a count of permits. `wait` (or acquire) takes a permit, blocking if the count is zero. `signal` (or release) adds a permit. If you start it at 3, up to three threads can be inside at once, which suits limiting access to a pool of three connections.

The key difference is ownership. A mutex has an **owner**: the thread that locked it must be the one to unlock it. A semaphore has no owner, it just counts, and any thread can signal it. That lets one thread signal and another wait, which makes semaphores useful for telling a thread that an event happened. A semaphore started at 1 (a binary semaphore) behaves like a lock but is not the same thing, because it has no owner.

## Deadlock

A **deadlock** is when a group of threads each wait for something another in the group holds, so none can ever move. Picture two threads and two locks. Thread 1 holds lock A and wants B. Thread 2 holds B and wants A. Both wait forever.

![two threads in a deadlock cycle](img/sys-deadlock.png)

Deadlock needs four things to be true at once, the **Coffman conditions**:

1. **Mutual exclusion**: a resource can be held by only one thread at a time.
2. **Hold and wait**: a thread holds one resource while waiting for another.
3. **No preemption**: a resource cannot be forcibly taken away from its holder.
4. **Circular wait**: there is a cycle of threads, each waiting for the next one's resource.

All four must hold. Remove any one and deadlock is impossible. This is why a question asking which is NOT a condition has the answer **preemption**: if resources could be taken away, that would break deadlock, so the actual condition is the lack of it (no preemption).

The most practical fix targets circular wait. Pick a **global lock ordering**, say A before B, and make every thread take locks in that order. Then thread 2 must also take A first. Whoever gets A first finishes both locks, releases them, and the other proceeds. A cycle would need some thread to hold a later lock while waiting for an earlier one, which the ordering forbids. Note this removes circular wait only. The locks are still exclusive, threads still hold one while waiting for another, and nothing is preempted.

Deadlock, starvation and a race are three different failures. In deadlock everyone in the group waits forever. In starvation one thread loses out while others progress. In a race nobody waits, the answer is just wrong.

## Virtual memory and paging

Every process believes it has a large private block of memory starting at address 0. These are **virtual addresses**. The real chips are **physical memory** (RAM). **Virtual memory** is the trick of mapping the first to the second, so processes are isolated from each other and can use more memory than the RAM has.

Memory is cut into fixed-size chunks, usually 4 KB. A chunk of virtual space is a **page**, a chunk of RAM is a **frame**. A **page table** records, for each virtual page of a process, which physical frame holds it (or that it is not in RAM). Each process has its own page table. The hardware unit that does the lookup on every access is the **MMU** (memory management unit), set up by the OS.

A worked example with 4 KB pages: virtual address 8200 is page 2 (8200 / 4096 = 2) at offset 8 (8200 - 8192). If the page table says page 2 lives in frame 7, the physical address is 7 x 4096 + 8 = 28680. The offset passes through unchanged, only the page number is translated.

![virtual address translation](img/sys-paging.png)

The table lookup itself is a memory read, so naively every memory access would cost two. To avoid this the MMU keeps the **TLB** (translation lookaside buffer): a small, very fast cache of recent page table entries. On a hit, translation is nearly free. On a miss the hardware walks the page table, then stores the result in the TLB. It is a cache of translations, not of disk data and not of network packets.

Sometimes the page table says the page is not in RAM: it was swapped out to disk, or never loaded yet. The access triggers a **page fault**. The OS takes over, finds a free frame, reads the page from disk, updates the page table and restarts the instruction. A page fault is a normal event, not an error by itself. (Touching an address that is not mapped at all is the case that becomes a crash, a segmentation fault.)

Disk is thousands of times slower than RAM, so faults are expensive. If RAM is full, the OS must evict a page to make room. The ideal victim is one you will not need soon. Policy **LRU** (least recently used) evicts the page untouched for the longest time, betting on **locality**: pages used recently are likely to be used again soon. The simpler **FIFO** policy evicts the page that was loaded earliest, regardless of use, which can throw out a page you are using constantly.

Now suppose the combined **working sets** (the pages each process is actively using) exceed physical memory. Every page brought in evicts a page that is needed again almost at once, so faults chain endlessly. The machine spends nearly all its time swapping pages and little real work gets done. This is **thrashing**. It is not a cache with many hits, not an idle CPU and not threads exiting. The fixes are more RAM, fewer running processes, or smaller working sets.

## TCP and UDP

Data crosses a network as **packets**, chunks that can be lost, duplicated, delayed or reordered on the way. The two main transport protocols decide what to do about that.

**UDP** does almost nothing. You hand it a datagram, it sends it, and that is that. It is connectionless, with no delivery guarantee and no ordering guarantee. Because it adds no waiting or bookkeeping it is fast, so it suits things where late data is useless anyway: live video, voice calls, games, DNS lookups.

**TCP** builds a reliable, ordered, connection-oriented **byte stream** on top of the same unreliable packets. It numbers the bytes, the receiver sends acknowledgements, and anything unacknowledged is retransmitted. The receiver reorders segments before handing them to the application. It also slows down if the network is congested. You pay in extra latency and setup, and you get "what I sent arrives intact and in order". Web pages, file transfers and email use TCP.

| Property | TCP | UDP |
|---|---|---|
| Connection | yes | no |
| Delivery guaranteed | yes | no |
| Ordered | yes | no |
| Overhead | higher | low |

Before TCP sends any data, the two ends set up a connection with the **three-way handshake**. Each side needs to announce its starting sequence number and know the other received it.

1. The client sends **SYN** ("synchronise", here is my starting number).
2. The server replies **SYN-ACK** (I acknowledge yours, and here is mine).
3. The client sends **ACK** (I acknowledge yours). Data can now flow.

![TCP three-way handshake](img/sys-handshake.png)

The handshake costs one round trip before the first byte of real data. To close a connection TCP uses **FIN** segments, so FIN belongs to closing, not opening.

Ports tell the OS which program on a machine should get a packet. The standard ports to know: HTTP uses 80, HTTPS uses **port 443**, SSH uses 22. Port 8080 is a common alternative for development web servers.

One more piece: **HTTP/3** does not use TCP. It runs on **QUIC**, a protocol built on top of UDP that supplies its own reliability and encryption (TLS 1.3 built in). One reason is **head-of-line blocking**. With HTTP/2 over TCP, many requests share one ordered stream, so one lost packet stalls all of them until it is retransmitted. QUIC streams are independent, so a loss only delays its own stream. HTTP/1.1 and HTTP/2 use TCP.

## DNS

Computers route by **IP address** (like 93.184.216.34) but people remember names. **DNS** (the Domain Name System) is the lookup service that maps a name to an IP address. It is the internet's phone book. It does not encrypt traffic, it does not route packets and it does not assign hardware (MAC) addresses.

![DNS lookup](img/sys-dns.png)

A lookup goes like this. Your program asks a **recursive resolver** (usually run by your ISP or a public service) for `www.example.com`. If it has the answer cached, it replies at once. If not, it asks a **root server**, which points to the `.com` servers, which point to the `example.com` **authoritative server**, which holds the real record. The resolver returns the answer and caches it for a time called the **TTL** (time to live), so the next lookup is fast.

DNS stores several record types:

| Record | Holds |
|---|---|
| A | name to IPv4 address |
| AAAA | name to IPv6 address |
| CNAME | name to another name |
| MX | mail server for a domain |
| TXT | free text (policies, checks) |

A **CNAME** record is an alias. Saying `www.example.com` is a CNAME for `example.com` means: to find my address, go look up that other name instead. The resolver follows the alias until it reaches an A or AAAA record. It does not itself hold an IP address. Aliases let many names follow one real name, so when the address changes you update it in one place.

## HTTP status codes

**HTTP** is a request and response protocol. A client sends a **method** (like GET) and a path, the server replies with a **status code** and usually a body. The first digit gives the family:

- 2xx: success.
- 3xx: redirection, look elsewhere.
- 4xx: the client did something wrong.
- 5xx: the server failed.

The codes worth knowing cold:

| Code | Meaning |
|---|---|
| 200 | OK |
| 201 | Created |
| 204 | No content |
| 301 | Moved permanently |
| 302, 307 | Temporary redirect |
| 401 | Unauthenticated |
| 403 | Forbidden |
| 404 | Not found |
| 429 | Too many requests |
| 500 | Internal server error |
| 502 | Bad gateway |
| 503 | Service unavailable |
| 504 | Gateway timeout |

**201 Created** means a new resource was made, typically in answer to a POST or PUT. A plain **200** is just OK. 204 means success with no body to return, and 202 means accepted for processing later.

**301 Moved permanently** tells clients the resource now lives at a new URL for good. Browsers and search engines can cache that and stop asking the old address. The temporary versions (302, 307) say "use this for now, keep asking me".

**404 Not found** means the server is up and reachable, it just has nothing at that path.

The pair people confuse is **401 vs 403**. The names are misleading. **401** means unauthenticated: you did not log in, or your credentials were bad, so the server does not know who you are. **403** means forbidden: the server knows exactly who you are, and you are not allowed to do this.

**429 Too many requests** means you are being rate limited. Servers often add a Retry-After header saying when to try again. We cover how limiting works in the rate limiting section.

**503 Service unavailable** means the server cannot handle the request right now, typically overload or maintenance, and it should recover. Compare **500**, a generic internal failure (a bug), and **502**, where a proxy or gateway got a bad reply from the server behind it. **504** is the same setup but the upstream timed out.

## HTTP methods and idempotence

The **method** says what the client wants done. GET reads a resource. POST sends data, typically to create something. PUT replaces a resource with the body you give it. PATCH changes part of it. DELETE removes it.

An operation is **idempotent** if doing it many times leaves the same end state as doing it once. It does not mean it never fails, it does not mean it can only run once and it has nothing to do with speed. It means a repeat is harmless.

Why care? Networks drop replies. A client sends a request, hears nothing back, and cannot tell whether the server received it. If the operation is idempotent, the client simply retries and the worst case is that nothing changes. If not, a retry could do the thing twice.

Compare two examples. `PUT /users/7` with a full profile: run it once or five times and user 7 ends up with that profile, so PUT is idempotent. `POST /orders` creates a new order every time, so five retries can create five orders. That is why **PUT** is the answer when asked which method is idempotent. GET and DELETE are also idempotent (deleting something already gone leaves it gone). POST typically is not, and PATCH only is if the patch is written that way, so you cannot rely on it.

```text
set balance = 100      idempotent (repeat is harmless)
balance = balance + 10  not idempotent (each repeat adds more)
```

Systems that need safe retries on a non-idempotent call, such as payments, add an **idempotency key**: a unique id the client sends so the server can recognise and ignore a duplicate.

## TLS and HTTPS

Plain HTTP travels as readable text, so anyone along the path can read or change it. **TLS** (Transport Layer Security) wraps the connection, and HTTP over TLS is **HTTPS**. TLS gives three things:

- **Encryption**: eavesdroppers see scrambled bytes.
- **Integrity**: tampering in transit is detected.
- **Authentication**: you can check you are talking to the real server, using its **certificate**, which is signed by a **certificate authority** your device trusts.

TLS does not compress responses, balance load or resolve names. Those belong elsewhere.

How do two strangers agree on a secret over a network anyone can watch? With **asymmetric cryptography**: each party has a public part and a private part, and clever maths lets them agree a shared secret (a key exchange such as ECDHE) without ever sending it. The server also proves its identity by signing with its private key, which its certificate vouches for.

![TLS asymmetric then symmetric](img/sys-tls.png)

Asymmetric operations are slow, though. So TLS uses them only at the start, to agree a **symmetric session key**: one shared key that both sides use to encrypt and decrypt, with a fast cipher like AES. All the bulk data after the handshake is protected by the symmetric key. So the asymmetric step is for agreeing a key, not for encrypting the data directly, and it is not signing every packet.

## Database indexes and schema

A **database index** is a separate data structure, usually a **B-tree**, that keeps the values of one or more columns in sorted order with pointers back to the rows. Without one, finding `WHERE email = 'a@b.com'` means a **table scan**: reading every row. With one, the database walks the tree in a handful of steps, like finding a name in a sorted phone book instead of reading every page.

```sql
CREATE INDEX idx_users_email ON users(email);
SELECT * FROM users WHERE email = 'a@b.com';   -- now fast
```

The catch: the index must stay in step with the table. Every insert, update or delete also has to update the index, and the index takes disk space. So an index speeds up **reads** at a cost to **writes**. It does not speed up backups, and more indexes mean slower writes.

Good schema design starts with keys. A **primary key** uniquely identifies each row in its own table. A **foreign key** is a column that holds the primary key value of a row in another table, linking the two and enforcing **referential integrity**: you cannot point at a customer that does not exist. In `orders(id, customer_id, total)`, `customer_id` is a foreign key to `customers(id)`. It identifies a row elsewhere, not its own row.

**Normalisation** organises tables to avoid storing the same fact in many places, which causes update mistakes. **3NF** (third normal form) removes **transitive dependencies**: a non-key column must depend on the key and nothing but the key. Example: a table `employees(id, department_id, department_name)`. Here `department_name` depends on `department_id`, which is not the key, so it depends on the key only indirectly. Fix it by moving departments into their own table and keeping only the foreign key.

The opposite move is **denormalisation**: deliberately duplicating data to avoid joins and make reads faster, accepting redundancy.

**NoSQL** stores (document, key-value, wide-column and so on) usually drop the fixed schema and are built to **scale horizontally**: spread across many machines. People pick them for a **flexible schema** (records need not share the same fields) or for scale. They typically give up multi-table joins and often some consistency guarantees, so they do not give you stronger ACID, and joins are not faster. It is not true that SQL is unsupported anywhere, plenty of systems run both.

## Transactions and ACID

A **transaction** groups several operations into one unit. Moving 50 pounds between accounts means subtract from one and add to the other. If the program crashes in between, money vanishes. Transactions prevent that. **ACID** is the set of four guarantees:

- **Atomicity**: all or nothing. If any step fails, everything is rolled back.
- **Consistency**: the data moves from one valid state to another, so constraints (keys, checks) still hold.
- **Isolation**: concurrent transactions do not interfere with each other.
- **Durability**: once committed, the data survives a crash or power loss.

How is durability achieved? With a **write-ahead log (WAL)**. Before changing the data pages, the database first appends a record describing the change to a log file and forces it to disk. Writing a log sequentially is cheap, whereas updating scattered data pages is slow so that is done later. If the machine crashes, on restart the database reads the log: committed changes not yet applied are **redone**, and unfinished ones are **undone**. The log gives durability and crash recovery (and underpins atomicity). It is not about faster reads, query planning or schema changes.

Isolation is the one with dials. Running transactions one at a time is perfectly safe but slow, so databases allow overlap and offer **isolation levels** that trade safety for speed. Weaker levels permit specific anomalies:

- A **dirty read**: you read data another transaction has changed but not yet committed. If it rolls back, you read something that never officially existed. It is not a cache or disk corruption problem.
- A **non-repeatable read**: you read the same row twice in one transaction and get different values because someone committed a change in between.
- A **phantom read**: you run the same range query twice, such as `WHERE age > 30`, and the second time new rows appear (or vanish) because another transaction inserted or deleted matching rows. The rows you already read did not change, the set did.

| Level | Dirty | Non-repeatable | Phantom |
|---|---|---|---|
| Read uncommitted | possible | possible | possible |
| Read committed | no | possible | possible |
| Repeatable read | no | no | possible |
| Serializable | no | no | no |

**Serializable** is the strongest standard level. It guarantees the result is as if the transactions ran one after the other in some order. It prevents all three anomalies but costs the most **concurrency**, since transactions wait or abort more. Repeatable read in the SQL standard still allows phantoms.

## Caching

A **cache** is a small, fast store holding copies of data that is slow to fetch, so repeat requests are cheap. A **hit** is found in the cache, a **miss** goes to the slower source. Because a cache is smaller than the data, something must go when it is full. That is the **eviction policy**.

**LRU** (least recently used) removes the entry accessed longest ago. It assumes recent use predicts future use. Suppose a cache holds 3 items and you access A, B, C, then A, then add D. Order of use, oldest first, is B, C, A. So B is evicted. (An MRU policy, most recently used, would do the opposite and remove the newest. Evicting by size or at random are other policies.)

Writes raise a new question: when you change a value, when does the real store find out?

![write-through versus write-back](img/sys-writepolicy.png)

**Write-through**: every write goes to the cache and the backing store together. The two always agree, which is simple and safe, but each write is as slow as the store.

**Write-back** (or write-behind): writes land only in the cache, and are flushed to the store later, in batches or on eviction. Writes are very fast. The risk is that data in the cache not yet flushed is lost if the cache dies. That is **data loss if the cache fails before the flush**, so the store may also be briefly behind the cache.

A third common case, **write-around** (writes skip the cache and go straight to the store), is not either of these.

A **CDN** (content delivery network) is a cache spread around the world. It keeps copies of files (images, scripts, videos) on **edge** servers near users. A user in Tokyo gets the file from a nearby edge server instead of crossing the ocean to the origin server. The delay of a network round trip is bounded by distance and the speed of light, so being closer cuts **latency**. A CDN does not speed up your database, add database replicas or change the transport protocol.

## Load balancing and sharding

One server has limits. **Horizontal scaling** means adding more machines rather than buying a bigger one. A **load balancer** sits in front, accepts client requests and spreads them across several identical servers. It also notices dead servers and stops sending them traffic.

![load balancer in front of servers](img/sys-lb.png)

The simplest policy is **round-robin**: cycle through the servers in order. Request 1 goes to server A, 2 to B, 3 to C, 4 back to A. It ignores how busy each server is or how fast it responds. **Least connections** is the load-aware alternative, sending each request to the server with the fewest active connections, and hashing the client IP gives the same client the same server.

Spreading requests is easy when servers are stateless. Spreading **data** is harder. When a database outgrows one machine you can **replicate**, keeping full copies on several machines (good for reads and survival), or **shard**. **Sharding** splits the data into pieces (shards) held on different nodes, chosen by a key such as user id. Each node holds only part of the rows, so both storage and writes scale. Replication copies the same data, sharding divides different data. They are often combined.

How do you choose the node for a key? The obvious way is `node = hash(key) mod N`. It works until N changes. Go from 4 nodes to 5 and `hash mod 4` becomes `hash mod 5` for every key, so nearly all keys now map elsewhere and nearly all data must move.

**Consistent hashing** fixes this. Place the nodes at positions around a circle (the **hash ring**). Hash each key onto the same circle and walk clockwise to the first node: that node owns the key. Now adding a node only takes over keys between it and its neighbour. Roughly 1/N of the keys move, instead of almost all.

![consistent hashing ring](img/sys-ring.png)

Removing a node is the mirror image: its keys pass to the next node clockwise. Real systems place each node at many points (virtual nodes) so load stays even. Note that consistent hashing is about minimal movement. It does not sort or encrypt keys and does not remove hash collisions.

## Distributed trade-offs

When data lives on several machines, the network between them can fail. A **network partition** means some nodes cannot talk to others, although each still runs. Partitions will happen in any real system, so you must plan for them.

The **CAP theorem** says that during a partition, a system must choose between two properties:

- **Consistency**: every read sees the most recent write (all nodes agree).
- **Availability**: every request to a working node gets a response.

Picture two database nodes holding the same value, and a cable cut between them. A client writes a new value to node 1. Then another client reads from node 2. Node 2 can refuse to answer until it can check with node 1, so it stays consistent but not available. Or it can answer with its old value, so it stays available but returns stale data, inconsistent. It cannot do both. You cannot skip partition tolerance by choosing not to have partitions, so the real choice is **C versus A** (the third letter, P, is not optional). When there is no partition you can usually have both.

Banks lean to consistency (better to refuse than to show a wrong balance). A social feed leans to availability (a slightly stale like count is fine).

## Rate limiting and reliability

A **rate limiter** protects a service from being overloaded by too many requests from one client (and returns 429 when it refuses). The **token bucket** is a standard algorithm. Imagine a bucket holding up to, say, 10 tokens. Tokens are added at a steady rate, such as 2 per second, until the bucket is full. Each request must take one token. If the bucket is empty, the request is rejected or delayed.

Work through it. The bucket is full at 10. A burst of 10 requests arrives at once: all pass and the bucket empties. An eleventh immediately after is refused. After one second 2 tokens have refilled, so 2 more requests pass. So the bucket allows short bursts up to its size, yet over time the average rate cannot exceed the refill rate. Token bucket is for **rate limiting**. It is unrelated to load balancing, sharding or leader election.

Services also have to talk about how reliable they are, and need precise vocabulary. An **SLO** (service level objective) is an internal target a team sets for itself, for example 99.9% of requests succeed each month. An **SLA** (service level agreement) is a contractual promise to customers, typically with penalties such as refunds if broken. Teams usually set the SLO tighter than the SLA so they have warning before they owe anyone money. So: internal target versus contractual promise.

Latency needs care too. An average hides the pain. If 99 requests take 100 ms and one takes 10 seconds, the average is about 200 ms, which looks fine, but one user in a hundred waited ten seconds. So engineers use **percentiles**. **p99 latency** is the 99th percentile: sort all request times, and 99% of them were at or below that value, so 1% were slower. In the example p99 is about 100 ms and the maximum is 10 s. The p99 is not the average of the slowest 1%, not "99% are slower", and not the maximum. High percentiles describe **tail latency**, which matters because a page that makes many backend calls is likely to hit at least one slow one.
