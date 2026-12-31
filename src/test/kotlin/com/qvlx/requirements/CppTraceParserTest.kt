package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CppTraceParserTest {
    @Test
    fun `lexer ignores declaration and marker text in C and Cpp literals and comments`() {
        val source = """
            const char* ordinary = "/// @requirements(\"FAKE\") void fake();";
            const char* prefixed = u8"const char* x;";
            const char* wide = L"/*! @requirements(\"FAKE-2\") */";
            const char* raw = R"tag( class Fake { void f(); }; /// @requirements("RAW") )tag";
            // @requirements("COMMENT") void commented();
            /* void block_comment(); */
            /// continued requirement text \
                void continued_fake();
            static int actual;
        """.trimIndent()

        val result = CppTraceParser.parse(source)

        assertEquals(listOf("ordinary", "prefixed", "wide", "raw", "actual"), result.items.map { it.name })
        assertTrue(result.strayMarkers.isEmpty())
        assertEquals(CppTraceParser.ItemKind.VARIABLE, result.items.last().kind)
    }

    @Test
    fun `Doxygen marker grammar supports positional and Rust-like keyed values`() {
        val source = """
            /// @requirements(
            ///   "REQ-1", "REQ-2",
            ///   jira_urls = [u8"https://example.test/1", R"(https://example.test/2)"],
            ///   value = "REQ-3",
            ///   description = "Checks \"all\"" ,
            ///   classification = "A",
            /// )
            void checked();

            /*! @requirements(value = "REQ-4") */
            class Controller {};
        """.trimIndent()

        val result = CppTraceParser.parse(source)
        val marker = result.items.first().marker

        assertNotNull(marker)
        assertEquals(listOf("REQ-1", "REQ-2"), marker!!.requirementIds)
        assertEquals(listOf("https://example.test/1", "https://example.test/2"), marker.jiraUrls)
        assertEquals("""Checks "all"""", marker.description)
        assertEquals("A", marker.classification)
        assertTrue(marker.problems.any { it.message.contains("Duplicate") })
        assertEquals(listOf("REQ-4"), result.items.last().marker?.requirementIds)
    }

    @Test
    fun `constructors destructors operators and overload signatures are named`() {
        val source = """
            namespace flight::detail {
                class Engine {
                public:
                    Engine();
                    ~Engine();
                    Engine& operator=(const Engine& other);
                    static int start(const std::vector< int > &values, int retries);
                private:
                    void hidden(const char* named = "x");
                };

                Engine::Engine() {}
                Engine::~Engine() = default;
                Engine& Engine::operator=(const Engine& other) { return *this; }
                int Engine::start(const std::vector<int>&, int n) { return n; }
            }
        """.trimIndent()

        val result = CppTraceParser.parse(source)
        val byName = result.items.groupBy { it.name }
        val engineType = byName.getValue("Engine").single { it.kind.isType }
        val constructor = byName.getValue("Engine").single { it.kind == CppTraceParser.ItemKind.CONSTRUCTOR && it.hasBody }
        val destructor = byName.getValue("~Engine").first()
        val assignment = byName.getValue("operator=").first()
        val startDeclaration = byName.getValue("start").single { !it.hasBody }
        val hidden = byName.getValue("hidden").single()

        assertEquals(listOf("flight", "detail"), engineType.namespacePath)
        assertEquals(CppTraceParser.ItemKind.CONSTRUCTOR, constructor.kind)
        assertEquals(CppTraceParser.ItemKind.DESTRUCTOR, destructor.kind)
        assertEquals(CppTraceParser.ItemKind.METHOD, assignment.kind)
        assertEquals("const std::vector<int>&,int", startDeclaration.parameterTypes)
        assertTrue(startDeclaration.isStatic)
        assertTrue(assignment.isPublic)
        assertFalse(hidden.isStatic)
        assertFalse(hidden.isPublic)
        assertEquals(
            "flight::detail::Engine::Engine()",
            constructor.declarationKey
        )
    }

    @Test
    fun `namespaces access extern C variables conditions and merge keys are preserved`() {
        val source = """
            namespace demo {
                /// @requirements("TYPE")
                struct State {
                    static int generation;
                    void tick();
                };

                int State::generation = 0;
            #if FEATURE_A
                void conditional();
            #else
                void conditional(long);
            #endif
            }

            extern "C" {
                /// @requirements("C-1")
                int c_entry(const unsigned char* bytes, size_t count);
            }
        """.trimIndent()

        val result = CppTraceParser.parse(source)
        val state = result.items.single { it.name == "State" }
        val fieldDeclarations = result.items.filter { it.name == "generation" }
        val conditional = result.items.filter { it.name == "conditional" }
        val entry = result.items.single { it.name == "c_entry" }

        assertTrue(fieldDeclarations.all { it.declarationKey == "demo::State::generation" })
        assertTrue(fieldDeclarations.all { it.isStatic })
        assertTrue(state.isPublic)
        assertEquals(listOf("(FEATURE_A)"), conditional[0].conditions)
        assertEquals(listOf("!(FEATURE_A)"), conditional[1].conditions)
        assertEquals("c_entry(const unsigned char*,size_t)", entry.declarationKey)
        assertEquals("const unsigned char*,size_t", entry.parameterTypes)
        assertTrue(fieldDeclarations.first().hasBody.not())
        assertEquals(entry, result.itemAtName(entry.nameOffset))
        assertTrue(fieldDeclarations.all { !it.kind.isType })
    }

    @Test
    fun `test macros and unsupported targets become stray instead of items`() {
        val source = """
            TEST(Safety, KeepsWorking) {
                CHECK(true);
            }

            class Holder {
                /// @requirements("FIELD")
                int field;
            };

            /// @requirements("STRAY")
            using Count = int;

            /// @requirements("FORWARD")
            class Forward;
        """.trimIndent()

        val result = CppTraceParser.parse(source)

        assertTrue(result.items.none { it.name == "TEST" || it.name == "CHECK" })
        assertEquals(listOf("Holder"), result.items.map { it.name })
        assertEquals(
            listOf("FIELD", "STRAY", "FORWARD"),
            result.strayMarkers.map { it.marker.requirementIds.single() }
        )
    }

    @Test
    fun `export macros and attributes do not become callable items`() {
        val result = CppTraceParser.parse(
            """
            /// @requirements("EXPORT")
            QVLX_API class Exported {};

            __attribute__((visibility("default")))
            void exported_function();
            """.trimIndent()
        )

        assertEquals(listOf("Exported", "exported_function"), result.items.map { it.name })
        assertEquals("EXPORT", result.items.first().marker!!.requirementIds.single())
        assertTrue(result.strayMarkers.isEmpty())
    }

    @Test
    fun `static and anonymous namespace declarations are private`() {
        val result = CppTraceParser.parse(
            """
            static void helper();
            static int value;
            constexpr int limit = 3;
            namespace {
                void internal();
                int counter;
            }
            void external();
            """.trimIndent()
        )

        assertFalse(result.items.single { it.name == "helper" }.isPublic)
        assertFalse(result.items.single { it.name == "value" }.isPublic)
        assertEquals(CppTraceParser.ItemKind.CONSTANT, result.items.single { it.name == "limit" }.kind)
        assertFalse(result.items.single { it.name == "internal" }.isPublic)
        assertFalse(result.items.single { it.name == "counter" }.isPublic)
        assertTrue(result.items.single { it.name == "external" }.isPublic)
    }

    @Test
    fun `function bodies calls pointer variables and arrays keep lexical categories`() {
        val result = CppTraceParser.parse(
            """
            /// @requirements("CALLBACK")
            void (*callback)(int value);
            Callback (*custom_callback)(int);

            class A {
            public:
                static void open();
            private:
                void reset();
            };
            void A::open() {}
            void A::reset() {}

            void set(int values[], int size) {
                call(values, size);
                int local = 0;
            }
            """.trimIndent()
        )

        assertEquals(
            CppTraceParser.ItemKind.VARIABLE,
            result.items.single { it.name == "callback" }.kind
        )
        assertTrue(result.items.single { it.name == "callback" }.isPublic)
        assertEquals("CALLBACK", result.items.single { it.name == "callback" }.marker!!.requirementIds.single())
        assertEquals(
            CppTraceParser.ItemKind.VARIABLE,
            result.items.single { it.name == "custom_callback" }.kind
        )
        val open = result.items.filter { it.name == "open" }
        assertTrue(open.first { !it.hasBody }.isPublic)
        assertTrue(open.first { !it.hasBody }.isStatic)
        assertFalse(open.first { it.hasBody }.visibilityKnown)
        val reset = result.items.filter { it.name == "reset" }
        assertFalse(reset.first { !it.hasBody }.isPublic)
        assertFalse(reset.first { it.hasBody }.visibilityKnown)
        assertEquals(
            listOf("open", "reset", "open", "reset", "set"),
            result.items.filter { it.kind.isFunction }.map { it.name }
        )
        assertEquals("int*,int", result.items.single { it.name == "set" }.parameterTypes)
        assertTrue(result.items.none { it.name == "call" || it.name == "local" })
    }

    @Test
    fun `array parameters use adjusted pointer types for header source merge`() {
        val items = CppTraceParser.parse(
            "void set(int values[], int count);\nvoid set(int elements[], int n) {}"
        ).items.filter { it.name == "set" }

        assertEquals(2, items.size)
        assertEquals(listOf("set(int*,int)"), items.map { it.declarationKey }.distinct())
    }

    @Test
    fun `top level parameter cv qualifiers do not create distinct signatures`() {
        val items = CppTraceParser.parse(
            """
            void scalar(const int value);
            void scalar(int value);
            void pointer(int* const value);
            void pointer(int* value);
            void pointee(const int* value);
            void reference(const int& value);
            """.trimIndent()
        ).items

        assertEquals(listOf("scalar(int)"), items.filter { it.name == "scalar" }
            .map { it.declarationKey }.distinct())
        assertEquals(listOf("pointer(int*)"), items.filter { it.name == "pointer" }
            .map { it.declarationKey }.distinct())
        assertEquals("pointee(const int*)", items.single { it.name == "pointee" }.declarationKey)
        assertEquals("reference(const int&)", items.single { it.name == "reference" }.declarationKey)
    }

    @Test
    fun `namespace const linkage is internal unless explicitly external or inline`() {
        val result = CppTraceParser.parse(
            """
            const int local_const = 1;
            constexpr int local_constant_expression = 2;
            extern const int external_const;
            inline const int inline_const = 3;
            const volatile int volatile_const = 4;
            namespace {
                int unnamed = 5;
            }
            """.trimIndent()
        )

        listOf("local_const", "local_constant_expression", "unnamed").forEach { name ->
            val item = result.items.single { it.name == name }
            assertTrue(item.isInternalLinkage, name)
            assertTrue(item.isFileLocal, name)
            assertFalse(item.isPublic, name)
        }
        listOf("external_const", "inline_const", "volatile_const").forEach { name ->
            val item = result.items.single { it.name == name }
            assertFalse(item.isInternalLinkage, name)
            assertFalse(item.isFileLocal, name)
            assertTrue(item.isPublic, name)
        }
    }

    @Test
    fun `C mode leaves ordinary top level const externally linked`() {
        val cItem = CppTraceParser.parse(
            "const int c_constant = 1;",
            CppTraceParser.LanguageMode.C
        ).items.single()
        val cppItem = CppTraceParser.parse("const int cpp_constant = 1;").items.single()

        assertFalse(cItem.isInternalLinkage)
        assertFalse(cItem.isFileLocal)
        assertTrue(cItem.isPublic)
        assertTrue(cppItem.isInternalLinkage)
        assertTrue(cppItem.isFileLocal)
    }

    @Test
    fun `later pointer qualifiers do not change earlier declarators`() {
        val items = CppTraceParser.parse(
            """
            int external_value, *const external_pointer = nullptr;
            const int first_constant = 1, second_constant = 2;
            """.trimIndent()
        ).items

        listOf("external_value", "external_pointer").forEach { name ->
            val item = items.single { it.name == name }
            assertEquals(CppTraceParser.ItemKind.VARIABLE, item.kind, name)
            assertFalse(item.isInternalLinkage, name)
            assertTrue(item.isPublic, name)
        }
        listOf("first_constant", "second_constant").forEach { name ->
            val item = items.single { it.name == name }
            assertEquals(CppTraceParser.ItemKind.CONSTANT, item.kind, name)
            assertTrue(item.isInternalLinkage, name)
            assertFalse(item.isPublic, name)
        }
    }

    @Test
    fun `shared specifiers ignore template const and skip function like attributes`() {
        val items = CppTraceParser.parse(
            """
            std::span<const int> bytes;
            alignas(16) const int aligned = 1;
            """.trimIndent()
        ).items

        val bytes = items.single { it.name == "bytes" }
        assertEquals(CppTraceParser.ItemKind.VARIABLE, bytes.kind)
        assertFalse(bytes.isInternalLinkage)
        val aligned = items.single { it.name == "aligned" }
        assertEquals(CppTraceParser.ItemKind.CONSTANT, aligned.kind)
        assertTrue(aligned.isInternalLinkage)
    }

    @Test
    fun `later const definition inherits same file extern linkage`() {
        val items = CppTraceParser.parse(
            "extern const int shared;\nconst int shared = 1;"
        ).items.filter { it.name == "shared" }

        assertEquals(2, items.size)
        assertTrue(items.all { !it.isFileLocal })
        assertTrue(items.all { it.isPublic })
        assertTrue(items.all { it.hasExplicitExtern })
    }

    @Test
    fun `braced namespace variable initializers do not expose their body declarations`() {
        val result = CppTraceParser.parse(
            """
            auto callback = []() {
                int lambda_local = 0;
                return lambda_local;
            };
            Widget object {
                call_inside_initializer()
            };
            int after = 1;
            void function() {
                int function_local = 0;
            }
            """.trimIndent()
        )

        assertEquals(
            listOf("callback", "object", "after", "function"),
            result.items.map { it.name }
        )
        assertTrue(result.items.single { it.name == "function" }.hasBody)
    }
}

class CppTraceNamingTest {
    @Test
    fun `naming helpers expose overload parent and test paths`() {
        val item = CppTraceParser.parse(
            "namespace demo { struct Widget { public: void run(const int& value, int n); }; }"
        ).items.single { it.name == "run" }

        assertEquals("demo::Widget::run(const int&,int)", CppTraceNaming.qualifiedName(item))
        assertEquals("Widget::run(const int&,int)", CppTraceNaming.displayName(item))
        assertEquals("demo::Widget", CppTraceNaming.parentName(item))
        assertTrue(CppTraceNaming.isTestPath("src/tests/widget_test.cpp", "widget_test.cpp"))
        assertFalse(CppTraceNaming.isTestPath("src/widget.cpp", "widget.cpp"))
    }
}
