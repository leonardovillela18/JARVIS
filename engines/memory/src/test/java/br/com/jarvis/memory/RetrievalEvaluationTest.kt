package br.com.jarvis.memory

import org.junit.Assert.*
import org.junit.Test

class RetrievalEvaluationTest {
    @Test fun holdout() {
        val facts=listOf("Estudo engenharia","Meu desktop tem duas telas","Meu empregador é a gráfica",
            "Minha ocupação é edição","Nasci em abril","Meu endereço é na praça","Tenho smartphone azul","Meu intervalo dura uma hora")
        val queries=listOf("Qual o meu curso?", "Fale do meu computador", "Qual a minha companhia?", "Fale da minha carreira",
            "Qual a data de nascimento?", "Onde moro?", "Qual é meu telefone?", "Quanto dura meu almoço?")
        val docs=facts.mapIndexed { i,text -> MemoryItem("$i",MemoryKind.LongTerm,"Fato $i",text,1,true) }
        val hits=queries.indices.count { i -> MemoryPolicy.select(queries[i],docs,100).firstOrNull()?.text==facts[i] }
        println("HOLDOUT_TOP1=$hits/${queries.size}")
        assertTrue(hits>=6)
    }
    @Test fun retrieval() {
        val facts=listOf("Leonardo trabalha com automação de processos no Grupo Toniello.",
            "Meu projeto de assistente virtual chama-se JARVIS.","Moro em Itu","Meu aniversário é em julho",
            "Meu telefone é azul","Minha empresa é pequena","Minha faculdade fica no centro","Almoço às doze")
        val docs=facts.mapIndexed { i,text -> MemoryItem("$i",MemoryKind.LongTerm,"Ficha $i",text,1,true) }
        val queries=listOf("Com o que eu trabalho?","Qual é o nome daquela inteligência artificial que estou desenvolvendo?",
            "Onde fica a minha residência?","Quando nasci?","Qual é meu celular?","Fale da minha firma",
            "Onde estudo?","Quando é meu intervalo?")
        val hits=queries.indices.count { i -> MemoryPolicy.select(queries[i],docs,100).firstOrNull()?.text==facts[i] }
        println("TOP1=$hits/${queries.size}")
        assertEquals(queries.size,hits)
        assertTrue(MemoryPolicy.select("Onde estudo?",docs.filterNot { it.id=="6" },100).isEmpty())
    }
}
