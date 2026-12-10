package io.go2d.core.scripting

import io.go2d.core.events.Console
import kotlin.math.pow

/**
 * GoScript: a small sandboxed scripting language for game logic.
 *
 * Features: variables, arithmetic, comparisons, if/else, while, functions,
 * return, comments, string interpolation-free concatenation with `+`.
 *
 * Security: interpreted AST walk with an instruction budget; no I/O, no
 * reflection, no host object traversal. Only values bound into [scope] are
 * reachable. Imported scripts are validated before execution.
 */

// ---------------------------------------------------------------------------
// Lexer
// ---------------------------------------------------------------------------

enum class TokenType {
    NUMBER, STRING, IDENT, TRUE, FALSE, NULL,
    PLUS, MINUS, STAR, SLASH, PERCENT, POW,
    EQ, NEQ, LT, GT, LE, GE,
    ASSIGN, PLUS_ASSIGN, MINUS_ASSIGN,
    AND, OR, NOT,
    LPAREN, RPAREN, LBRACE, RBRACE, LBRACKET, RBRACKET,
    COMMA, DOT, SEMICOLON, COLON,
    IF, ELSE, WHILE, FOR, IN, FUN, RETURN, BREAK, CONTINUE, VAR,
    EOF,
}

data class Token(
    val type: TokenType,
    val text: String,
    val line: Int,
    val column: Int,
)

class ScriptSyntaxException(message: String, val line: Int) : RuntimeException("$line: $message")

class Lexer(private val source: String) {
    private var pos = 0
    private var line = 1
    private var column = 1

    fun tokenize(): List<Token> {
        val tokens = mutableListOf<Token>()
        while (true) {
            val t = next() ?: break
            tokens += t
        }
        tokens += Token(TokenType.EOF, "", line, column)
        return tokens
    }

    private fun peek(offset: Int = 0): Char =
        if (pos + offset < source.length) source[pos + offset] else '\u0000'

    private fun advance(): Char {
        val c = source[pos++]
        if (c == '\n') {
            line++
            column = 1
        } else {
            column++
        }
        return c
    }

    private fun next(): Token? {
        while (pos < source.length) {
            val c = peek()
            when {
                c == ' ' || c == '\t' || c == '\r' || c == '\n' -> advance()
                c == '/' && peek(1) == '/' -> while (pos < source.length && peek() != '\n') advance()
                c == '/' && peek(1) == '*' -> {
                    advance(); advance()
                    while (pos < source.length && !(peek() == '*' && peek(1) == '/')) advance()
                    if (pos < source.length) { advance(); advance() }
                }
                else -> break
            }
        }
        if (pos >= source.length) return null

        val startLine = line
        val startCol = column
        val c = advance()

        fun tok(type: TokenType, text: String) = Token(type, text, startLine, startCol)

        // Numbers
        if (c.isDigit() || (c == '.' && peek().isDigit())) {
            var text = c.toString()
            while (peek().isDigit()) text += advance()
            if (peek() == '.' && peek(1).isDigit()) {
                text += advance()
                while (peek().isDigit()) text += advance()
            }
            return tok(TokenType.NUMBER, text)
        }

        // Strings
        if (c == '"' || c == '\'') {
            val quote = c
            val sb = StringBuilder()
            while (pos < source.length && peek() != quote) {
                val ch = advance()
                if (ch == '\\' && pos < source.length) {
                    val esc = advance()
                    sb.append(
                        when (esc) {
                            'n' -> '\n'
                            't' -> '\t'
                            'r' -> '\r'
                            '\\' -> '\\'
                            '"' -> '"'
                            '\'' -> '\''
                            else -> esc
                        },
                    )
                } else {
                    sb.append(ch)
                }
            }
            if (pos >= source.length) throw ScriptSyntaxException("Unterminated string", startLine)
            advance() // closing quote
            return tok(TokenType.STRING, sb.toString())
        }

        // Identifiers / keywords
        if (c.isLetter() || c == '_') {
            var text = c.toString()
            while (peek().isLetterOrDigit() || peek() == '_') text += advance()
            val type = when (text) {
                "if" -> TokenType.IF
                "else" -> TokenType.ELSE
                "while" -> TokenType.WHILE
                "for" -> TokenType.FOR
                "in" -> TokenType.IN
                "fun" -> TokenType.FUN
                "return" -> TokenType.RETURN
                "break" -> TokenType.BREAK
                "continue" -> TokenType.CONTINUE
                "var" -> TokenType.VAR
                "true" -> TokenType.TRUE
                "false" -> TokenType.FALSE
                "null" -> TokenType.NULL
                "and" -> TokenType.AND
                "or" -> TokenType.OR
                "not" -> TokenType.NOT
                else -> TokenType.IDENT
            }
            return tok(type, text)
        }

        // Operators
        fun two(a: Char, b: Char): Boolean = c == a && peek() == b

        if (two('=', '=')) { advance(); return tok(TokenType.EQ, "==") }
        if (two('!', '=')) { advance(); return tok(TokenType.NEQ, "!=") }
        if (two('<', '=')) { advance(); return tok(TokenType.LE, "<=") }
        if (two('>', '=')) { advance(); return tok(TokenType.GE, ">=") }
        if (two('&', '&')) { advance(); return tok(TokenType.AND, "&&") }
        if (two('|', '|')) { advance(); return tok(TokenType.OR, "||") }
        if (two('+', '=')) { advance(); return tok(TokenType.PLUS_ASSIGN, "+=") }
        if (two('-', '=')) { advance(); return tok(TokenType.MINUS_ASSIGN, "-=") }
        if (two('*', '*')) { advance(); return tok(TokenType.POW, "**") }

        return when (c) {
            '+' -> tok(TokenType.PLUS, "+")
            '-' -> tok(TokenType.MINUS, "-")
            '*' -> tok(TokenType.STAR, "*")
            '/' -> tok(TokenType.SLASH, "/")
            '%' -> tok(TokenType.PERCENT, "%")
            '<' -> tok(TokenType.LT, "<")
            '>' -> tok(TokenType.GT, ">")
            '=' -> tok(TokenType.ASSIGN, "=")
            '!' -> tok(TokenType.NOT, "!")
            '(' -> tok(TokenType.LPAREN, "(")
            ')' -> tok(TokenType.RPAREN, ")")
            '{' -> tok(TokenType.LBRACE, "{")
            '}' -> tok(TokenType.RBRACE, "}")
            '[' -> tok(TokenType.LBRACKET, "[")
            ']' -> tok(TokenType.RBRACKET, "]")
            ',' -> tok(TokenType.COMMA, ",")
            '.' -> tok(TokenType.DOT, ".")
            ';' -> tok(TokenType.SEMICOLON, ";")
            ':' -> tok(TokenType.COLON, ":")
            else -> throw ScriptSyntaxException("Unexpected character '$c'", startLine)
        }
    }
}

// ---------------------------------------------------------------------------
// Parser -> AST
// ---------------------------------------------------------------------------

sealed class AstNode {
    data class NumberLit(val value: Double) : AstNode()
    data class StringLit(val value: String) : AstNode()
    data class BoolLit(val value: Boolean) : AstNode()
    class NullLit : AstNode()
    data class Variable(val name: String) : AstNode()
    data class Assign(val name: String, val op: String, val value: AstNode) : AstNode()
    data class Binary(val left: AstNode, val op: String, val right: AstNode) : AstNode()
    data class Unary(val op: String, val operand: AstNode) : AstNode()
    data class Logical(val op: String, val left: AstNode, val right: AstNode) : AstNode()
    data class Call(val callee: String, val args: List<AstNode>) : AstNode()
    data class If(val condition: AstNode, val thenBlock: Block, val elseBlock: Block?) : AstNode()
    data class While(val condition: AstNode, val body: Block) : AstNode()
    data class For(
        val varName: String,
        val from: AstNode,
        val to: AstNode,
        val body: Block,
    ) : AstNode()

    data class FunDecl(val name: String, val params: List<String>, val body: Block) : AstNode()
    data class Return(val value: AstNode?) : AstNode()
    class Break : AstNode()
    class Continue : AstNode()
    data class VarDecl(val name: String, val initializer: AstNode?) : AstNode()
    data class Block(val statements: List<AstNode>) : AstNode()
    data class Program(val statements: List<AstNode>) : AstNode()
}

class Parser(private val tokens: List<Token>) {
    private var pos = 0

    private fun peek(offset: Int = 0): Token = tokens[minOf(pos + offset, tokens.size - 1)]
    private fun advance(): Token = tokens[pos++]
    private fun check(type: TokenType): Boolean = peek().type == type
    private fun match(vararg types: TokenType): Boolean {
        if (types.contains(peek().type)) {
            advance()
            return true
        }
        return false
    }

    private fun expect(type: TokenType, what: String): Token {
        if (!check(type)) {
            throw ScriptSyntaxException("Expected $what but found '${peek().text}'", peek().line)
        }
        return advance()
    }

    fun parseProgram(): AstNode.Program {
        val stmts = mutableListOf<AstNode>()
        while (!check(TokenType.EOF)) stmts += parseStatement()
        return AstNode.Program(stmts)
    }

    private fun parseStatement(): AstNode = when {
        match(TokenType.VAR) -> parseVarDecl()
        match(TokenType.IF) -> parseIf()
        match(TokenType.WHILE) -> parseWhile()
        match(TokenType.FOR) -> parseFor()
        match(TokenType.FUN) -> parseFunDecl()
        match(TokenType.RETURN) -> {
            val value = if (check(TokenType.SEMICOLON) || check(TokenType.RBRACE)) null else parseExpression()
            match(TokenType.SEMICOLON)
            AstNode.Return(value)
        }
        match(TokenType.BREAK) -> { match(TokenType.SEMICOLON); AstNode.Break() }
        match(TokenType.CONTINUE) -> { match(TokenType.SEMICOLON); AstNode.Continue() }
        check(TokenType.LBRACE) -> parseBlock()
        else -> {
            val expr = parseExpression()
            match(TokenType.SEMICOLON)
            expr
        }
    }

    private fun parseVarDecl(): AstNode {
        val name = expect(TokenType.IDENT, "variable name").text
        val init = if (match(TokenType.ASSIGN)) parseExpression() else null
        match(TokenType.SEMICOLON)
        return AstNode.VarDecl(name, init)
    }

    private fun parseIf(): AstNode {
        expect(TokenType.LPAREN, "'('")
        val cond = parseExpression()
        expect(TokenType.RPAREN, "')'")
        val thenBlock = parseBlock()
        val elseBlock = if (match(TokenType.ELSE)) {
            if (match(TokenType.IF)) {
                // else if -> wrap in block (IF token already consumed)
                AstNode.Block(listOf(parseIf()))
            } else parseBlock()
        } else null
        return AstNode.If(cond, thenBlock, elseBlock)
    }

    private fun parseWhile(): AstNode {
        expect(TokenType.LPAREN, "'('")
        val cond = parseExpression()
        expect(TokenType.RPAREN, "')'")
        return AstNode.While(cond, parseBlock())
    }

    private fun parseFor(): AstNode {
        expect(TokenType.LPAREN, "'('")
        val varName = expect(TokenType.IDENT, "loop variable").text
        expect(TokenType.ASSIGN, "'='")
        val from = parseExpression()
        expect(TokenType.COMMA, "','")
        val to = parseExpression()
        expect(TokenType.RPAREN, "')'")
        return AstNode.For(varName, from, to, parseBlock())
    }

    private fun parseFunDecl(): AstNode {
        val name = expect(TokenType.IDENT, "function name").text
        expect(TokenType.LPAREN, "'('")
        val params = mutableListOf<String>()
        if (!check(TokenType.RPAREN)) {
            do {
                params += expect(TokenType.IDENT, "parameter name").text
            } while (match(TokenType.COMMA))
        }
        expect(TokenType.RPAREN, "')'")
        return AstNode.FunDecl(name, params, parseBlock())
    }

    private fun parseBlock(): AstNode.Block {
        expect(TokenType.LBRACE, "'{'")
        val stmts = mutableListOf<AstNode>()
        while (!check(TokenType.RBRACE) && !check(TokenType.EOF)) {
            stmts += parseStatement()
        }
        expect(TokenType.RBRACE, "'}'")
        return AstNode.Block(stmts)
    }

    private fun parseExpression(): AstNode = parseAssignment()

    private fun parseAssignment(): AstNode {
        val expr = parseOr()
        if (check(TokenType.ASSIGN) || check(TokenType.PLUS_ASSIGN) || check(TokenType.MINUS_ASSIGN)) {
            val op = advance().text
            if (expr !is AstNode.Variable) {
                throw ScriptSyntaxException("Invalid assignment target", peek().line)
            }
            val value = parseExpression()
            return AstNode.Assign(expr.name, op, value)
        }
        return expr
    }

    private fun parseOr(): AstNode {
        var left = parseAnd()
        while (match(TokenType.OR)) {
            left = AstNode.Logical("or", left, parseAnd())
        }
        return left
    }

    private fun parseAnd(): AstNode {
        var left = parseEquality()
        while (match(TokenType.AND)) {
            left = AstNode.Logical("and", left, parseEquality())
        }
        return left
    }

    private fun parseEquality(): AstNode {
        var left = parseComparison()
        while (check(TokenType.EQ) || check(TokenType.NEQ)) {
            val op = advance().text
            left = AstNode.Binary(left, op, parseComparison())
        }
        return left
    }

    private fun parseComparison(): AstNode {
        var left = parseTerm()
        while (check(TokenType.LT) || check(TokenType.GT) || check(TokenType.LE) || check(TokenType.GE)) {
            val op = advance().text
            left = AstNode.Binary(left, op, parseTerm())
        }
        return left
    }

    private fun parseTerm(): AstNode {
        var left = parseFactor()
        while (check(TokenType.PLUS) || check(TokenType.MINUS)) {
            val op = advance().text
            left = AstNode.Binary(left, op, parseFactor())
        }
        return left
    }

    private fun parseFactor(): AstNode {
        var left = parsePower()
        while (check(TokenType.STAR) || check(TokenType.SLASH) || check(TokenType.PERCENT)) {
            val op = advance().text
            left = AstNode.Binary(left, op, parsePower())
        }
        return left
    }

    private fun parsePower(): AstNode {
        val left = parseUnary()
        if (check(TokenType.POW)) {
            val op = advance().text
            return AstNode.Binary(left, op, parsePower())
        }
        return left
    }

    private fun parseUnary(): AstNode = when {
        match(TokenType.MINUS) -> AstNode.Unary("-", parseUnary())
        match(TokenType.NOT) -> AstNode.Unary("!", parseUnary())
        else -> parseCall()
    }

    private fun parseCall(): AstNode {
        var expr = parsePrimary()
        if (check(TokenType.LPAREN) && expr is AstNode.Variable) {
            advance()
            val args = mutableListOf<AstNode>()
            if (!check(TokenType.RPAREN)) {
                do {
                    args += parseExpression()
                } while (match(TokenType.COMMA))
            }
            expect(TokenType.RPAREN, "')'")
            expr = AstNode.Call(expr.name, args)
        }
        return expr
    }

    private fun parsePrimary(): AstNode = when {
        check(TokenType.NUMBER) -> AstNode.NumberLit(advance().text.toDouble())
        check(TokenType.STRING) -> AstNode.StringLit(advance().text)
        check(TokenType.TRUE) -> { advance(); AstNode.BoolLit(true) }
        check(TokenType.FALSE) -> { advance(); AstNode.BoolLit(false) }
        check(TokenType.NULL) -> { advance(); AstNode.NullLit() }
        check(TokenType.IDENT) -> AstNode.Variable(advance().text)
        match(TokenType.LPAREN) -> {
            val e = parseExpression()
            expect(TokenType.RPAREN, "')'")
            e
        }
        else -> throw ScriptSyntaxException("Unexpected token '${peek().text}'", peek().line)
    }
}

// ---------------------------------------------------------------------------
// Interpreter
// ---------------------------------------------------------------------------

class ReturnSignal(val value: Any?) : RuntimeException()
class BreakSignal : RuntimeException()
class ContinueSignal : RuntimeException()

/** Built-in functions exposed to scripts. */
fun interface ScriptFunction {
    fun call(args: List<Any?>): Any?
}

class ScriptRuntime(
    private val budget: Int = 200_000,
) {
    private val globals = HashMap<String, Any?>()
    private val functions = HashMap<String, AstNode.FunDecl>()
    private var instructions = 0

    val exposedFunctions = HashMap<String, ScriptFunction>()

    fun setGlobal(name: String, value: Any?) {
        globals[name] = value
    }

    fun getGlobal(name: String): Any? = globals[name]

    fun resetBudget() {
        instructions = 0
    }

    /** Parses and validates a script without running it (import-time check). */
    fun validate(source: String): List<String> {
        val errors = mutableListOf<String>()
        try {
            val tokens = Lexer(source).tokenize()
            val program = Parser(tokens).parseProgram()
            // Collect function declarations to catch duplicates early.
            val names = HashSet<String>()
            for (stmt in program.statements) {
                if (stmt is AstNode.FunDecl && !names.add(stmt.name)) {
                    errors += "Duplicate function '${stmt.name}'"
                }
            }
        } catch (e: ScriptSyntaxException) {
            errors += e.message ?: "Syntax error"
        }
        return errors
    }

    fun execute(source: String): Any? {
        val errors = validate(source)
        if (errors.isNotEmpty()) {
            errors.forEach { Console.error("GoScript: $it", "script") }
            throw ScriptSyntaxException(errors.first(), 0)
        }
        val tokens = Lexer(source).tokenize()
        val program = Parser(tokens).parseProgram()
        resetBudget()
        val scope = Scope(globals, isGlobal = true)
        return try {
            execBlock(program.statements, scope)
            null
        } catch (e: ReturnSignal) {
            e.value
        }
    }

    private inner class Scope(
        val vars: MutableMap<String, Any?>,
        val isGlobal: Boolean = false,
        val parent: Scope? = null,
    ) {
        fun lookup(name: String): Any? {
            var s: Scope? = this
            while (s != null) {
                if (s.vars.containsKey(name)) return s.vars[name]
                s = s.parent
            }
            return null
        }

        fun assign(name: String, value: Any?) {
            var s: Scope? = this
            while (s != null) {
                if (s.vars.containsKey(name)) {
                    s.vars[name] = value
                    return
                }
                s = s.parent
            }
            // New global assignment.
            globals[name] = value
        }

        fun declare(name: String, value: Any?) {
            vars[name] = value
        }
    }

    private fun tick() {
        if (++instructions > budget) {
            Console.error("GoScript aborted: instruction budget ($budget) exceeded", "script")
            throw IllegalStateException("script budget exceeded")
        }
    }

    private fun execBlock(stmts: List<AstNode>, scope: Scope): Any? {
        var last: Any? = null
        for (stmt in stmts) {
            last = exec(stmt, scope)
        }
        return last
    }

    private fun exec(node: AstNode, scope: Scope): Any? {
        tick()
        when (node) {
            is AstNode.VarDecl -> {
                val v = node.initializer?.let { eval(it, scope) }
                scope.declare(node.name, v)
                return v
            }
            is AstNode.Assign -> {
                val v = eval(node.value, scope)
                val current = scope.lookup(node.name)
                val result = when (node.op) {
                    "=" -> v
                    "+=" -> numeric(current) + numeric(v)
                    "-=" -> numeric(current) - numeric(v)
                    else -> v
                }
                scope.assign(node.name, result)
                return result
            }
            is AstNode.If -> {
                return if (truthy(eval(node.condition, scope))) {
                    execBlock(node.thenBlock.statements, Scope(HashMap(), parent = scope))
                } else {
                    node.elseBlock?.let { execBlock(it.statements, Scope(HashMap(), parent = scope)) }
                }
            }
            is AstNode.While -> {
                var guard = 0
                while (truthy(eval(node.condition, scope))) {
                    tick()
                    try {
                        execBlock(node.body.statements, Scope(HashMap(), parent = scope))
                    } catch (_: BreakSignal) {
                        break
                    } catch (_: ContinueSignal) {
                        // continue
                    }
                    if (++guard > budget) {
                        throw IllegalStateException("while loop exceeded budget")
                    }
                }
                return null
            }
            is AstNode.For -> {
                val from = numeric(eval(node.from, scope)).toInt()
                val to = numeric(eval(node.to, scope)).toInt()
                val step = if (to >= from) 1 else -1
                var i = from
                while (i != to + step) {
                    tick()
                    val inner = Scope(HashMap(), parent = scope)
                    inner.declare(node.varName, i.toDouble())
                    try {
                        execBlock(node.body.statements, inner)
                    } catch (_: BreakSignal) {
                        break
                    } catch (_: ContinueSignal) {
                        // continue
                    }
                    i += step
                }
                return null
            }
            is AstNode.FunDecl -> {
                functions[node.name] = node
                return null
            }
            is AstNode.Return -> throw ReturnSignal(node.value?.let { eval(it, scope) })
            is AstNode.Break -> throw BreakSignal()
            is AstNode.Continue -> throw ContinueSignal()
            is AstNode.Block -> return execBlock(node.statements, Scope(HashMap(), parent = scope))
            else -> return eval(node, scope)
        }
    }

    private fun eval(node: AstNode, scope: Scope): Any? {
        tick()
        return when (node) {
            is AstNode.NumberLit -> node.value
            is AstNode.StringLit -> node.value
            is AstNode.BoolLit -> node.value
            is AstNode.NullLit -> null
            is AstNode.Variable -> {
                val v = scope.lookup(node.name)
                if (v == null && !globals.containsKey(node.name)) {
                    // Allow built-ins to fall through as null without erroring hard.
                    null
                } else v
            }
            is AstNode.Unary -> {
                val v = eval(node.operand, scope)
                when (node.op) {
                    "-" -> -numeric(v)
                    "!" -> !truthy(v)
                    else -> null
                }
            }
            is AstNode.Binary -> {
                val l = eval(node.left, scope)
                val r = eval(node.right, scope)
                binaryOp(node.op, l, r)
            }
            is AstNode.Logical -> {
                when (node.op) {
                    "and" -> if (truthy(eval(node.left, scope))) truthy(eval(node.right, scope)) else false
                    "or" -> if (truthy(eval(node.left, scope))) true else truthy(eval(node.right, scope))
                    else -> false
                }
            }
            is AstNode.Call -> evalCall(node, scope)
            is AstNode.If, is AstNode.While, is AstNode.For,
            is AstNode.Assign, is AstNode.VarDecl, is AstNode.Block,
            is AstNode.FunDecl, is AstNode.Return, is AstNode.Break, is AstNode.Continue,
            -> exec(node, scope)
            is AstNode.Program -> execBlock(node.statements, scope)
        }
    }

    private fun evalCall(node: AstNode.Call, scope: Scope): Any? {
        val args = node.args.map { eval(it, scope) }

        // User-defined functions.
        val decl = functions[node.callee]
        if (decl != null) {
            if (decl.params.size != args.size) {
                throw ScriptSyntaxException(
                    "Function '${node.callee}' expects ${decl.params.size} args, got ${args.size}",
                    0,
                )
            }
            val inner = Scope(HashMap(), parent = scope)
            decl.params.forEachIndexed { i, p -> inner.declare(p, args[i]) }
            return try {
                execBlock(decl.body.statements, inner)
                null
            } catch (e: ReturnSignal) {
                e.value
            }
        }

        // Host-exposed built-ins.
        val builtin = exposedFunctions[node.callee]
        if (builtin != null) return builtin.call(args)

        // Built-in language functions.
        return when (node.callee) {
            "print" -> {
                Console.info(args.joinToString(" ") { it?.toString() ?: "null" }, "script")
                null
            }
            "abs" -> kotlin.math.abs(numeric(args.getOrNull(0)))
            "min" -> minOf(numeric(args.getOrNull(0)), numeric(args.getOrNull(1)))
            "max" -> maxOf(numeric(args.getOrNull(0)), numeric(args.getOrNull(1)))
            "floor" -> kotlin.math.floor(numeric(args.getOrNull(0)))
            "ceil" -> kotlin.math.ceil(numeric(args.getOrNull(0)))
            "sqrt" -> kotlin.math.sqrt(numeric(args.getOrNull(0)))
            "pow" -> numeric(args.getOrNull(0)).pow(numeric(args.getOrNull(1)))
            "len" -> when (val v = args.getOrNull(0)) {
                is String -> v.length.toDouble()
                else -> 0.0
            }
            "str" -> args.getOrNull(0)?.toString() ?: ""
            "num" -> numeric(args.getOrNull(0))
            "clamp" -> kotlin.math.min(
                kotlin.math.max(numeric(args.getOrNull(0)), numeric(args.getOrNull(1))),
                numeric(args.getOrNull(2)),
            )
            else -> throw ScriptSyntaxException("Unknown function '${node.callee}'", 0)
        }
    }

    private fun binaryOp(op: String, l: Any?, r: Any?): Any? = when (op) {
        "+" -> {
            if (l is String || r is String) "${renderValue(l)}${renderValue(r)}"
            else numeric(l) + numeric(r)
        }
        "-" -> numeric(l) - numeric(r)
        "*" -> numeric(l) * numeric(r)
        "/" -> {
            val d = numeric(r)
            if (d == 0.0) {
                Console.warn("GoScript division by zero", "script")
                0.0
            } else numeric(l) / d
        }
        "%" -> {
            val d = numeric(r)
            if (d == 0.0) 0.0 else numeric(l) % d
        }
        "**" -> numeric(l).pow(numeric(r))
        "==" -> looseEquals(l, r)
        "!=" -> !looseEquals(l, r)
        "<" -> numeric(l) < numeric(r)
        ">" -> numeric(l) > numeric(r)
        "<=" -> numeric(l) <= numeric(r)
        ">=" -> numeric(l) >= numeric(r)
        else -> null
    }

    private fun looseEquals(l: Any?, r: Any?): Boolean = when {
        l == null && r == null -> true
        l == null || r == null -> false
        l is String || r is String -> l.toString() == r.toString()
        l is Boolean || r is Boolean -> truthy(l) == truthy(r)
        else -> kotlin.math.abs(numeric(l) - numeric(r)) < 1e-9
    }

    /** Renders values for string concatenation: whole doubles print without .0. */
    private fun renderValue(v: Any?): String = when (v) {
        null -> ""
        is Double -> if (v == kotlin.math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()
        is Float -> if (v == kotlin.math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()
        else -> v.toString()
    }

    private fun numeric(v: Any?): Double = when (v) {
        is Number -> v.toDouble()
        is Boolean -> if (v) 1.0 else 0.0
        is String -> v.toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    private fun truthy(v: Any?): Boolean = when (v) {
        is Boolean -> v
        is Number -> v.toDouble() != 0.0
        is String -> v.isNotEmpty() && v != "false"
        null -> false
        else -> true
    }
}
