package com.antigravity.note.ui.uml

import java.util.UUID

object ProUmlTemplates {

    fun blankClassStarter(dark: Boolean = false): ProUmlDocument {
        val a = ProUmlNode(
            id = UUID.randomUUID().toString(),
            kind = ProUmlNodeKind.CLASS,
            x = 200f, y = 160f, width = 240f, height = 165f,
            title = "OrderService",
            stereotype = "<<service>>",
            attributes = listOf("- repo: OrderRepository", "- taxRate: Double"),
            methods = listOf("+ createOrder(items): Order", "+ cancel(orderId): Boolean"),
            accent = ProUmlAccent.AMBER
        )
        return ProUmlDocument(title = "New UML Diagram", nodes = listOf(a), isDarkCanvas = dark)
    }

    fun cleanArchitecture(dark: Boolean = false): ProUmlDocument {
        val ctrl = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.CLASS,
            x = 80f, y = 160f, width = 220f, height = 155f,
            title = "OrderController", stereotype = "<<controller>>",
            attributes = listOf("- service: OrderService"),
            methods = listOf("+ postOrder(req): Response"),
            accent = ProUmlAccent.EMERALD
        )
        val svc = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.CLASS,
            x = 390f, y = 160f, width = 225f, height = 155f,
            title = "OrderService", stereotype = "<<service>>",
            attributes = listOf("- repo: OrderRepo"),
            methods = listOf("+ checkout(cart): Receipt"),
            accent = ProUmlAccent.AMBER
        )
        val repo = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.INTERFACE,
            x = 710f, y = 160f, width = 220f, height = 140f,
            title = "OrderRepository", stereotype = "<<interface>>",
            methods = listOf("+ save(order): Order", "+ findById(id): Order?"),
            accent = ProUmlAccent.TEAL
        )
        val db = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.ENTITY_TABLE,
            x = 710f, y = 390f, width = 220f, height = 150f,
            title = "orders_table", stereotype = "<<table>>",
            attributes = listOf("PK id: UUID", "FK user_id: UUID", "total_cents: BIGINT"),
            accent = ProUmlAccent.VIOLET
        )
        return ProUmlDocument(
            title = "Clean Architecture",
            nodes = listOf(ctrl, svc, repo, db),
            edges = listOf(
                ProUmlEdge(fromNodeId = ctrl.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = svc.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DIRECTED, label = "invokes", fromMultiplicity = "1", toMultiplicity = "1"),
                ProUmlEdge(fromNodeId = svc.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = repo.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DEPENDENCY, label = "depends"),
                ProUmlEdge(fromNodeId = db.id, fromAnchor = ProUmlAnchor.TOP, toNodeId = repo.id, toAnchor = ProUmlAnchor.BOTTOM, relation = ProUmlRelation.IMPLEMENTATION, label = "stores")
            ),
            isDarkCanvas = dark
        )
    }

    fun classInheritanceHierarchy(dark: Boolean = false): ProUmlDocument {
        val base = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.ABSTRACT_CLASS,
            x = 290f, y = 70f, width = 240f, height = 155f,
            title = "PaymentMethod", stereotype = "<<abstract>>",
            attributes = listOf("# amountCents: Long", "# currency: String"),
            methods = listOf("+ authorize(): Boolean"),
            accent = ProUmlAccent.AMBER
        )
        val card = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.CLASS,
            x = 120f, y = 310f, width = 230f, height = 150f,
            title = "CreditCardPay",
            attributes = listOf("- last4: String", "- network: String"),
            methods = listOf("+ authorize(): Boolean"),
            accent = ProUmlAccent.EMERALD
        )
        val upi = ProUmlNode(
            id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.CLASS,
            x = 460f, y = 310f, width = 230f, height = 150f,
            title = "UpiInstantPay",
            attributes = listOf("- vpaId: String"),
            methods = listOf("+ authorize(): Boolean"),
            accent = ProUmlAccent.TEAL
        )
        return ProUmlDocument(
            title = "Class Inheritance Hierarchy",
            nodes = listOf(base, card, upi),
            edges = listOf(
                ProUmlEdge(fromNodeId = card.id, fromAnchor = ProUmlAnchor.TOP, toNodeId = base.id, toAnchor = ProUmlAnchor.BOTTOM, relation = ProUmlRelation.INHERITANCE, routing = ProUmlRouting.ORTHOGONAL),
                ProUmlEdge(fromNodeId = upi.id, fromAnchor = ProUmlAnchor.TOP, toNodeId = base.id, toAnchor = ProUmlAnchor.BOTTOM, relation = ProUmlRelation.INHERITANCE, routing = ProUmlRouting.ORTHOGONAL)
            ),
            isDarkCanvas = dark
        )
    }

    fun sequenceFlow(dark: Boolean = false): ProUmlDocument {
        val user = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.ACTOR, x = 80f, y = 110f, title = "Client", accent = ProUmlAccent.AMBER)
        val api = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.LIFELINE, x = 280f, y = 100f, title = "API Gateway", accent = ProUmlAccent.EMERALD)
        val cache = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.LIFELINE, x = 510f, y = 100f, title = "Redis Cache", accent = ProUmlAccent.CORAL)
        return ProUmlDocument(
            title = "Sequence Interaction",
            nodes = listOf(user, api, cache),
            edges = listOf(
                ProUmlEdge(fromNodeId = user.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = api.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DIRECTED, routing = ProUmlRouting.STRAIGHT, label = "1. GET /feed"),
                ProUmlEdge(fromNodeId = api.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = cache.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DIRECTED, routing = ProUmlRouting.STRAIGHT, label = "2. lookup(key)")
            ),
            isDarkCanvas = dark
        )
    }

    fun useCaseSystem(dark: Boolean = false): ProUmlDocument {
        val actor = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.ACTOR, x = 60f, y = 170f, title = "Student", accent = ProUmlAccent.AMBER)
        val boundary = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.SYSTEM_BOUNDARY, x = 220f, y = 70f, width = 360f, height = 340f, title = "InkFlow Study System", accent = ProUmlAccent.GRAPHITE)
        val uc1 = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.USE_CASE, x = 300f, y = 140f, title = "Write A4 Notes", accent = ProUmlAccent.EMERALD)
        val uc2 = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.USE_CASE, x = 300f, y = 270f, title = "Export Book PDF", accent = ProUmlAccent.TEAL)
        return ProUmlDocument(
            title = "Use Case Diagram",
            nodes = listOf(boundary, actor, uc1, uc2),
            edges = listOf(
                ProUmlEdge(fromNodeId = actor.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = uc1.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.ASSOCIATION, routing = ProUmlRouting.STRAIGHT),
                ProUmlEdge(fromNodeId = actor.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = uc2.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.ASSOCIATION, routing = ProUmlRouting.STRAIGHT)
            ),
            isDarkCanvas = dark
        )
    }

    fun stateMachineFlow(dark: Boolean = false): ProUmlDocument {
        val init = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.INITIAL, x = 80f, y = 170f, title = "", accent = ProUmlAccent.AMBER)
        val draft = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.STATE, x = 190f, y = 155f, title = "Drafting", accent = ProUmlAccent.EMERALD)
        val check = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.DECISION, x = 420f, y = 147f, title = "Valid?", accent = ProUmlAccent.AMBER)
        val done = ProUmlNode(id = UUID.randomUUID().toString(), kind = ProUmlNodeKind.FINAL, x = 610f, y = 168f, title = "", accent = ProUmlAccent.CORAL)
        return ProUmlDocument(
            title = "State Machine",
            nodes = listOf(init, draft, check, done),
            edges = listOf(
                ProUmlEdge(fromNodeId = init.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = draft.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DIRECTED, routing = ProUmlRouting.STRAIGHT),
                ProUmlEdge(fromNodeId = draft.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = check.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DIRECTED, routing = ProUmlRouting.STRAIGHT, label = "submit"),
                ProUmlEdge(fromNodeId = check.id, fromAnchor = ProUmlAnchor.RIGHT, toNodeId = done.id, toAnchor = ProUmlAnchor.LEFT, relation = ProUmlRelation.DIRECTED, routing = ProUmlRouting.STRAIGHT, label = "[yes]")
            ),
            isDarkCanvas = dark
        )
    }
}
