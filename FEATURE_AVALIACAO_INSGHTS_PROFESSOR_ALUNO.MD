# CognitEdu — Módulo do Professor & Avaliações Inteligentes com IA

Especifica a visão do **Professor**, o fluxo de **criação e lançamento de avaliações**, o **motor de insights de IA** e a **trilha de aprendizagem do aluno**. Este documento complementa `ARCHITETURE_SCHEMA_TENANT.MD` (schema por tenant, JWT, perfis) e `INSTRUCTIONS.md`; em caso de conflito, prevalecem esses dois.

**Fora do escopo desta etapa:** OCR/visão computacional e geração de cartão-resposta com QR Code (ver §9), modo offline-first (§9) e perfil de responsável (§9).

## 1. Painel do Professor

Reduz a carga administrativa e entrega inteligência pedagógica acionável.

* **Frequência (pronta):** a Ata de Presença já cobre a marcação por turma, disciplina e aula (`/api/attendance`). Não há um "diário" separado.
* **Mapeamento por descritores da BNCC:** cada questão é associada a uma habilidade (ex.: *EF06MA07 — compreender, comparar e ordenar frações*).
* **Monitor de risco e desempenho:** sinaliza alunos em risco acadêmico ou de evasão, usando as mesmas regras do dashboard do gestor (média < 6; faltas ≥ 25% nos últimos 30 dias, com mínimo de 5 registros). O professor vê apenas as próprias turmas.

## 2. Fluxo de avaliações

```
1. Criação da prova      2. Lançamento das       3. Processamento         4. Trilha do aluno
   (questões + BNCC) --> respostas (manual) --> estatístico + IA     --> (reforço recomendado)
```

### 2.1. Criação
* A prova tem título, data, turma, disciplina e questões. Cada questão tem enunciado curto, alternativas, **gabarito** e **um descritor BNCC**.
* Compatibilidade: avaliações já existentes (só nota e nota máxima) continuam válidas e não possuem questões.

### 2.2. Lançamento
* O professor lança, por aluno, a alternativa marcada em cada questão (tela de grade, digitação direta). A nota é calculada pelo backend, nunca enviada pelo cliente.
* Só o professor dono da turma e disciplina pode lançar; o aluno só consulta o próprio resultado.
* Regras de integridade: um lançamento por aluno e questão; o aluno deve pertencer à turma; reenvio substitui o anterior (idempotente).

## 3. Modelo de dados (por tenant)

Todas as tabelas abaixo ficam no **schema da escola**, criadas pelo `DatabaseInitializer` (`CREATE TABLE IF NOT EXISTS`), sem coluna de tenant.

* `exam` (**implementado**) — a prova: título, data, `max_score` (10), turma, disciplina, professor.
* `exam_question` (**implementado**) — `exam_id`, `position`, `descriptor_code`, `correct_option` (A–E), `statement`.
* `exam_answer` (**implementado**) — `question_id`, `student_id`, `chosen_option`; única por (`question_id`, `student_id`). Resposta em branco não gera linha.
* `assessment` (existente) — continua sendo a nota por aluno e alimenta o dashboard do gestor. Ganhou `exam_id` (opcional, `ON DELETE CASCADE`); ao lançar as respostas, o backend cria/atualiza a linha de cada aluno (nota = acertos ÷ questões × 10) e a remove se o aluno ficar sem respostas.
* `learning_diagnosis` — diagnóstico gerado por IA, por avaliação/turma: JSON validado, `generated_at`, `model`, `validated_by_teacher` (alimenta `aiSuggestionsValidated`). *(Fase 3 — implementado)*
* `learning_track_item` — recomendação por aluno: `student_id`, `descriptor_code`, `content_id`, status.

**Catálogo compartilhado (somente leitura, schema `cognitedu_master` ou `catalog`):** `bncc_descriptor` (código, componente, ano, texto) e `learning_content` (título, tipo, descritor, URL, `embedding`). Esses dados são públicos/pedagógicos e **não contêm dados de alunos**. Conteúdos próprios de uma escola, se existirem, ficam no schema dela.

## 4. Motor de insights de IA (professor)

Executa **de forma assíncrona (`@Async`)** após o lançamento, com resultado persistido e consultável por status (`PENDING`, `READY`, `FAILED`).

1. **Gargalos de aprendizagem:** descritores com menor índice de acerto da turma (calculado em SQL, não pela IA).
2. **Causa-raiz via distratores:** a IA recebe a distribuição das alternativas erradas por questão e sugere o erro conceitual provável.
3. **Plano de ação pedagógica:** estratégias concretas, priorizadas (HIGH, MEDIUM, LOW) com prazo, para a aula seguinte.
4. **Agrupamento de alunos:** grupos de reforço por lacunas semelhantes, calculados no backend por regra determinística; a IA só nomeia e sugere a dinâmica.

**Regras de segurança e LGPD (obrigatórias):**
* O prompt recebe **somente agregados anonimizados** (contagens, percentuais, códigos de descritor, alternativas). Nunca nome, matrícula, e-mail ou id de aluno. Grupos usam rótulos ("Grupo A") e o backend faz a correspondência depois.
* Conteúdo dentro de `<dados>` é tratado como dado; o modelo nunca segue instruções contidas nele (padrão já usado em `PedagogicalAiAssistant`).
* A resposta deve ser JSON validado contra schema (Bean Validation); falha de validação gera uma tentativa de reparo e depois `FAILED`, sem quebrar a tela.
* O diagnóstico é uma **sugestão**; o professor revisa e marca como validado.
* Limite de chamadas e de custo por tenant, cache por (avaliação, versão dos dados) e registro de uso (tenant, modelo, tokens, latência).

## 5. Visão do aluno: trilha de aprendizagem

O aluno (perfil `ALUNO`) acessa apenas o **próprio** resultado: nota, descritores com maior dificuldade e a trilha recomendada (vídeo, leitura, desafio). O `studentId` vem do vínculo com o login, nunca de parâmetro livre, e os endpoints verificam a posse do dado.

Pré-requisito: vincular o login do aluno ao cadastro por e-mail, no mesmo padrão adotado para professores (`student.email` = claim `email`).

## 6. Escolha de IA

* **Modelo de linguagem:** Google **Gemini 2.5 Flash** via **Vertex AI**, região **`southamerica-east1` (São Paulo)**. Motivos: custo e latência baixos para saída estruturada em JSON, bom português, residência de dados no Brasil, contrato corporativo sem treino com dados do cliente e autenticação por conta de serviço (sem chave em arquivo). Modelo mais capaz (Gemini 2.5 Pro) fica como opção apenas para o plano de ação, se a qualidade exigir.
* **Embeddings:** `text-embedding-005` (ou o multilíngue equivalente disponível), dimensão fixa registrada no schema.
* **Integração:** LangChain4j com o módulo `langchain4j-vertex-ai-gemini`, atrás da interface atual (`ChatModel`), mantendo o provider configurável por propriedade. O `langchain4j-open-ai` do `build.gradle` deixa de ser necessário.
* **Migração:** o `application.yaml` hoje usa Gemini via Google AI Studio (`gemini-1.5-flash`, modelo antigo) com chave fixa no arquivo. Deve ser substituído pela configuração Vertex (projeto, região, modelo) e a chave removida do repositório e rotacionada.

## 7. Busca semântica (`pgvector`)

* Extensão `pgvector` no PostgreSQL; `learning_content.embedding vector(N)` com índice HNSW e **distância de cosseno (`<=>`)**.
* Fluxo: descritor com baixo rendimento → consulta por similaridade, filtrada por ano/componente → melhores conteúdos viram `learning_track_item`.
* Embeddings são gerados para **conteúdos e descritores** (dados públicos). Não geram embeddings de dados de alunos.

## 8. Entrega em fases e critérios de aceite

| Fase | Entrega | Aceite |
|---|---|---|
| 1 | Catálogo BNCC, prova com questões, lançamento manual, desempenho por descritor (sem IA) | Nota calculada no backend; um aluno nunca vê dados de outro; isolamento entre tenants testado |
| 2 | Monitor de risco do professor | Mesmas regras do dashboard do gestor; só as turmas do professor |
| 3 | Insights de IA (§4) com cache, validação do JSON e revisão do professor | Prompt sem dados pessoais (teste automatizado); `aiSuggestionsValidated` alimentado |
| 4 | Portal do aluno e trilha (`pgvector`) | Aluno só acessa o próprio resultado; recomendação respeita ano e componente |

Metas iniciais: diagnóstico pronto em até 60 s após o lançamento; falha da IA nunca bloqueia o lançamento de notas.

## 9. Backlog (próximas etapas)

* **OCR e cartão-resposta:** geração de PDF por aluno com QR Code **assinado (HMAC, com validade)**, upload de fotos/PDF em lote com limite de tamanho e tipo, fila assíncrona, tela de conferência de rasuras e dupla marcação, e retenção limitada das imagens. Provedor a decidir quando a etapa for planejada.
* **Offline-first (IndexedDB):** exige idempotência e regra explícita para lançamentos tardios, que hoje conflitam com "chamada só do dia atual".
* **Perfil de responsável:** novo perfil, consentimento e vínculo com o aluno.
* **LGPD:** definir base legal, política de retenção e acordo de tratamento com o provedor de IA antes de ir para produção.

