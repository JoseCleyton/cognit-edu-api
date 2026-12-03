# Plano: licenças, permissões e cobrança

## Objetivo

Expandir o CognitEdu para atender redes de ensino, escolas e professores particulares, preservando o isolamento dos dados e permitindo configurar perfis e permissões dentro dos limites de cada licença.

Este documento é um plano: **as funcionalidades abaixo não estão necessariamente implementadas**.

## Decisões já tomadas

- Haverá três tipos de licença: **rede**, **escola** e **particular**.
- Uma licença de rede abrangerá várias escolas, como em uma rede municipal ou estadual.
- O gestor da rede terá visão consolidada da rede; usuários escolares ficarão restritos à própria escola.
- Os perfis e suas permissões serão personalizáveis pelo administrador do cliente, respeitando os limites da licença.
- Cada pessoa terá acesso a um único espaço com o mesmo login. O acesso consolidado do gestor de rede é parte do escopo desse espaço, não acesso independente a outras contas.
- A cobrança será integrada ao Asaas, com Pix avulso, cartão e Pix Automático.
- Após inadimplência e período de carência, o acesso será bloqueado até a regularização.
- Clientes existentes serão migrados com licença provisória e revisados manualmente.
- A licença de rede é contratada para a rede, e suas escolas herdam a licença. A rede cadastra suas escolas, e cada escola administra os próprios professores.
- O professor particular possui licença e espaço independentes, sem vínculo com uma rede. Ele poderá administrar seus alunos, turmas e disciplinas.
- Preços hipotéticos iniciais: R$ 50 por mês e R$ 500 por ano, iguais para os três tipos de licença e alteráveis pelo administrador master no painel.
- A licença terá data final inclusiva no horário de Brasília; vencimento bloqueia o acesso operacional, inclusive sessões existentes.
- Após a confirmação do pagamento, novos usuários receberão por SMTP o identificador de login e um link de uso único, válido por 24 horas, para definir a própria senha. O token é armazenado como hash.
- Nenhum dado existente deve ser apagado agora.

## Situação atual e impacto

- O schema administrativo `cognitedu_master` guarda redes, tenants e usuários. Cada tenant tem schema próprio e atualmente pertence obrigatoriamente a uma rede.
- O usuário tem um único perfil e vínculo de rede ou tenant. A autenticação valida esses vínculos e emite JWT com perfil e escopo.
- As regras atuais usam `@PreAuthorize` por papel; a resolução do tenant usa o JWT validado. Não confiar em tenant ou permissão fornecidos pelo cliente.
- Provas e presenças dependem de vínculo entre professor, turma e disciplina. Na experiência particular, o professor precisará administrar seus alunos e grupos sem depender de secretaria.
- O provisionamento administrativo atual não possui API de negócio completa. O tipo de licença não é um mecanismo de cobrança ou autorização já existente.
- Antes da implantação, remover credenciais expostas da configuração, revogá-las e revisar as configurações de demonstração e o segredo JWT.

## Modelo proposto

### Licença e escopo

- **Rede:** uma contratação para uma rede, com escolas vinculadas e isolamento de dados por escola. O gestor consulta apenas a rede autorizada.
- **Escola:** uma contratação para uma escola e seu espaço isolado, sem expor ao cliente conceitos de rede desnecessários.
- **Particular:** uma contratação para um professor e seu espaço isolado, com alunos e grupos próprios.

O modelo interno para escola e particular deve ser definido durante o desenho técnico: adaptar a obrigatoriedade de rede ou criar uma representação interna apropriada. Não criar redes fictícias sem avaliar os efeitos em autenticação, relatórios e migração.

### Separação de responsabilidades

- **Cliente/contratante:** entidade responsável pela contratação.
- **Licença:** tipo, escopo contratado, estado, vigência e funcionalidades autorizadas.
- **Plano:** catálogo de recursos e limites comerciais; valores e franquias ainda precisam de definição.
- **Assinatura:** ciclo de cobrança e estado financeiro, associado à licença.
- **Perfil:** conjunto nomeado de permissões atribuído a usuários no escopo permitido.
- **Permissão:** ação específica sobre um recurso; a autorização efetiva também depende do vínculo e do escopo do usuário.

O desenho físico e os nomes das entidades são propostas, sujeitos à revisão técnica e às regras comerciais. Não assumir que um identificador de plano ou um papel no frontend concede acesso.

### Permissões personalizáveis

1. Definir um catálogo explícito de permissões por recurso e ação, com perfis iniciais para cada tipo de licença.
2. Permitir ao administrador do cliente criar ou ajustar perfis somente dentro do escopo autorizado e dos recursos incluídos na licença.
3. Garantir que ninguém conceda a si ou a outros privilégios superiores aos que pode administrar; ações de plataforma continuam exclusivas do administrador do SaaS.
4. Verificar licença, permissão, vínculo e propriedade/escopo do recurso no backend. Esconder menus no frontend não substitui autorização.
5. Registrar alterações de perfis e permissões em trilha de auditoria.
6. Definir como alterações e revogações atingem sessões e JWTs já emitidos; testes devem comprovar que uma permissão removida não permanece utilizável indefinidamente.
7. Ter uma política segura para o último administrador do cliente, evitando perda acidental de acesso e escalada de privilégio.

## Etapas de implementação

**Andamento:** além das migrações `03` a `05`, a migration `06-self-service-onboarding.sql` adiciona os campos de contratação, eventos idempotentes, ativação por token e suporte a tenants sem rede. A página inicial leva ao cadastro em duas etapas: dados e escolha entre Individual, Escola e Rede; depois, período e forma de pagamento. Os preços iniciais são R$ 50/mês e R$ 500/ano, iguais para os três tipos e configuráveis pelo administrador. O backend já integra checkout Asaas para Pix/cartão, autorização Pix Automático, webhooks protegidos e idempotentes, provisionamento após confirmação e e-mail com link de ativação. O painel master lista as solicitações e seus dados; a tela de retorno permite consultar novamente o status. A validação CPF/CNPJ inclui dígitos verificadores. O build Angular e os testes direcionados do backend passaram; os testes frontend também passaram. A migration ainda precisa ser aplicada e ensaiada em banco descartável. Pagamentos reais, webhooks públicos e envio SMTP não foram testados: faltam credenciais e validação no sandbox. Renovação de períodos, inadimplência/carência e permissões personalizáveis ainda precisam ser concluídas; a ativação inicial não equivale a uma integração comercial pronta para produção. O acesso Individual/Escola/Rede cria um espaço e papel inicial, mas a matriz final de permissões e os fluxos desses papéis ainda precisam ser validados.

### 0. Preparação e definições

- [ ] Proteger as credenciais e configurações de ambiente antes de qualquer piloto externo.
- [ ] Inventariar endpoints, papéis, telas e operações existentes para montar a matriz de acesso.
- [ ] Definir modelo de contratação, limites, duração da carência, regras de vencimento e tratamento dos dados.
- [x] Escolher o provedor de pagamento e definir os métodos iniciais (Asaas: Pix, cartão e Pix Automático).
- [ ] Definir em que condições uma licença de rede pode ser criada e o que acontece quando tem menos de duas escolas; não bloquear o provisionamento inicial sem uma regra comercial explícita.

### 1. Dados e migração

- [ ] Projetar tabelas e relacionamentos para contratante, licença, planos, assinatura, perfis, permissões e auditoria no schema administrativo.
- [ ] Especificar o vínculo entre licença, rede e tenant para os três tipos, garantindo que um recurso pertença ao escopo correto.
- [ ] Criar migração versionada para bancos existentes e atualizar a inicialização de bancos novos; `CREATE TABLE IF NOT EXISTS` isoladamente não migra tabelas existentes.
- [ ] Preparar backup, ensaio da migração, verificação de integridade e estratégia de rollback.
- [ ] Gerar licenças provisórias para clientes existentes sem alterar seus dados ou cortar acesso; deixar cada classificação sujeita à revisão manual.
- [ ] Compatibilizar usuários, vínculos e perfis atuais com o novo modelo, sem criar acesso cruzado entre escolas.

### 2. Autenticação e autorização

- [ ] Adaptar login, emissão de JWT e resolução de escopo aos três tipos de licença, mantendo um único espaço por login.
- [ ] Implementar autorização centralizada e migração gradual dos controladores, cobrindo endpoints escolares, de rede, de administração e do aluno.
- [ ] Aplicar a política de licença e assinatura tanto no login quanto nas requisições protegidas; definir como invalidar ou revalidar tokens já emitidos.
- [ ] Permitir caminhos necessários à regularização de cobrança e suporte mesmo quando o acesso operacional estiver bloqueado, sem expor dados protegidos.
- [ ] Testar que gestor só consulta sua rede e que usuários escolares e particulares só acessam seu espaço.

### 3. Gestão de licenças e permissões

- [ ] Criar operações administrativas para provisionar licença, plano, espaço e administrador inicial.
- [ ] Criar gestão de usuários, perfis e permissões para o administrador do cliente, com validação de limites no servidor.
- [ ] Definir e implementar limites comerciais de forma consistente, inclusive em operações concorrentes.
- [ ] Exibir no frontend o tipo de licença, os recursos disponíveis e mensagens claras para acesso negado ou limite atingido.
- [ ] Registrar auditoria das alterações de licença, perfis, permissões e vínculos.

### 4. Experiência do professor particular

- [ ] Criar fluxo de entrada e configuração do espaço particular.
- [ ] Permitir cadastrar e gerenciar alunos, disciplinas e grupos dentro do espaço autorizado.
- [ ] Reaproveitar avaliações e trilhas, adaptando os vínculos internos sem exigir uma secretaria ou rede na interface.
- [ ] Definir a experiência de insights individuais e revisar os dados enviados ao provedor de IA, especialmente quando envolverem menores.
- [ ] Validar os fluxos existentes de escola e rede para evitar regressões.

### 5. Assinatura e pagamentos

- [x] Implementar contratação inicial Asaas com checkout e autorização Pix Automático, mantendo regras de negócio no serviço de acesso.
- [ ] Implementar e testar renovação, cancelamento e consulta/reconciliação de situação conforme os recursos efetivamente contratados.
- [x] Processar webhooks autenticados e idempotentes para confirmação inicial, autorização, recusa e expiração; tratar eventos de renovação e fora de ordem continua pendente.
- [ ] Modelar estados e transições da assinatura e da licença, incluindo falha de pagamento, carência, bloqueio e reativação.
- [ ] Garantir bloqueio ao fim da carência e reativação após confirmação do pagamento, inclusive para sessões já abertas.
- [ ] Não armazenar dados sensíveis de cartão; usar os mecanismos do provedor e definir retenção mínima para identificadores e eventos.
- [ ] Testar com ambiente de homologação do provedor, sem cobrar clientes reais.

### 6. Validação e lançamento

- [ ] Testar permissões por tipo de licença, perfil e escopo, incluindo tentativas de acesso e de escalada indevidos.
- [ ] Testar isolamento entre escolas da mesma rede, entre redes, entre particulares e entre contas institucionais e particulares.
- [ ] Testar migração com dados representativos, licenças provisórias, rollback e preservação do acesso.
- [ ] Testar limites, expiração, carência, inadimplência, reativação e eventos de pagamento duplicados ou atrasados.
- [ ] Testar os fluxos existentes de presença, avaliações, insights, portal do aluno e dashboard consolidado.
- [ ] Criar monitoramento e procedimentos operacionais para falha de cobrança, sincronização de webhooks e suporte.
- [ ] Atualizar documentação, configurar ambientes e realizar piloto controlado antes da disponibilização ampla.

## Critérios de aceite

1. É possível provisionar cada tipo de licença com seu escopo, sem misturar dados entre clientes ou escolas.
2. O administrador do cliente configura perfis sem ultrapassar os recursos licenciados ou seus próprios limites administrativos.
3. O gestor visualiza somente dados consolidados da própria rede; usuários escolares e particulares permanecem restritos ao seu espaço.
4. A alteração ou remoção de permissões e a suspensão da licença afetam acessos existentes conforme a política definida e testada.
5. Uma assinatura inadimplente é bloqueada após a carência definida e volta a funcionar após a confirmação da regularização.
6. Clientes existentes mantêm seus dados e acesso provisório até revisão manual.
7. Os fluxos existentes continuam funcionando e há testes automatizados para os cenários críticos de acesso, migração e cobrança.

## Questões ainda em aberto

- Regras de renovação, falha de cobrança, cancelamento e eventual reembolso no Asaas.
- Duração da carência, forma de comunicação ao cliente, cancelamento, reembolso, exclusão e retenção dos dados.
- Limites e funcionalidades de cada plano, incluindo uso de IA e eventual teste gratuito.
- Matriz inicial de permissões e quais perfis o administrador do cliente pode criar ou modificar em cada licença.
- Procedimento para contratação e provisionamento inicial, inclusive administradores e escolas em uma rede.
- Regras para atendimento individual, alunos menores de idade e responsabilidades de privacidade; validar com orientação jurídica adequada.
- Como será tratado um mesmo indivíduo que precise de licença particular e atuação institucional, dado que múltiplos espaços por login não fazem parte do escopo atual.
