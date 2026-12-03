# Arquitetura de autenticação e multi-tenancy

## Contexto e tecnologias

- Backend: Spring Boot 4 e Java 25.
- Banco de dados: PostgreSQL.
- Isolamento dos dados escolares: schema-per-tenant, com um schema por escola/tenant.
- Schema administrativo: `cognitedu_master`, separado dos schemas escolares.

## Modelo de identidade e acesso

- O Administrador Geral do SaaS administra os usuários, redes, escolas e vínculos no schema `cognitedu_master`.
- A aplicação mantém acesso de runtime restrito ao schema administrativo para autenticar usuários e consultar seus vínculos. Operações de criação, alteração e auditoria administrativa ficam restritas ao Administrador Geral.
- Cada usuário tem identificador, e-mail único normalizado, nome, hash de senha, perfil e vínculos de acesso.
- Perfis previstos: `MASTER_ADMIN`, `GESTOR`, `PROFESSOR`, `ALUNO` e `SECRETARIO`.
- Usuários escolares são vinculados às escolas/tenants aos quais têm acesso.
- O `GESTOR` é vinculado a uma rede, não a um único tenant, e pode visualizar todos os tenants associados àquela rede.
- O domínio do e-mail pode auxiliar na localização de uma rede cadastrada, mas não é prova de identidade nem concede acesso por si só. Os vínculos registrados no schema administrativo são a fonte de autorização.
- Senhas nunca são armazenadas em texto puro; devem ser armazenadas com hash apropriado para senhas.
- O cadastro e a manutenção dos registros master são provisionados pelo Administrador Geral fora da API de negócio atual.
- Em desenvolvimento local, o seeder opcional pode criar uma conta de teste por perfil, com senha BCrypt configurada pelo ambiente; ele é desativado por padrão e não deve ser habilitado em produção.

## Autenticação e JWT

1. O serviço de autenticação recebe e-mail e senha, localiza a conta no schema administrativo e valida a senha.
2. Se a conta estiver ativa e as credenciais forem válidas, emite um JWT assinado com identificador do usuário, perfil e escopo autorizado.
3. Para usuários escolares, o escopo do token identifica o tenant ativo autorizado. Para `GESTOR`, identifica a rede; não deve fixar um único tenant escolar.
4. O JWT deve ter expiração e ser validado pelo Spring Security, incluindo assinatura e claims de emissor, audiência e validade temporal. Senhas e dados sensíveis não devem ser incluídos no token.
5. A autorização dos endpoints deve usar as authorities derivadas do perfil e validar também o escopo do recurso. O perfil `GESTOR` só pode consultar dados dos tenants pertencentes à sua rede.
6. Política inicial nos endpoints escolares existentes: `PROFESSOR` tem leitura; `SECRETARIO` tem leitura e escrita; `ALUNO` não acessa esses endpoints administrativos sem operações específicas e filtradas por aluno. Endpoints de gestão de rede são exclusivos de `GESTOR`.

## Resolução de tenant nas requisições

- O Spring Security autentica e valida o JWT antes da execução do `TenantInterceptor`.
- O interceptor usa a identidade e as claims já validadas pelo Spring Security; não decodifica nem valida tokens por conta própria.
- Em endpoints escolares, o contexto recebe o tenant autorizado indicado pela claim do JWT. A seleção de outro tenant não é suportada no fluxo atual; se for adicionada, deve verificar o vínculo antes de emitir/atualizar o token.
- Um `GESTOR` não recebe um schema escolar arbitrário no contexto. Endpoints de gestão consultam uma projeção consolidada da rede ou usam um serviço de leitura que percorre exclusivamente os tenants vinculados à rede autenticada.
- O tenant nunca pode ser autorizado apenas por um header ou pelo domínio do e-mail.
- O `TenantContext` deve ser limpo com `TenantContext.clear()` em `afterCompletion`, inclusive quando a requisição falhar.
- O schema `cognitedu_master` não deve ser adicionado ao `search_path` geral dos schemas escolares. O acesso administrativo deve ser explicitamente controlado e não pode expor tabelas master por meio de consultas escolares.
- O tenant escolar é obtido exclusivamente da claim `tenant_id`; o cabeçalho `X-Tenant-ID` não seleciona nem autoriza schemas. Contas `GESTOR` e `MASTER_ADMIN` são rejeitadas nos endpoints escolares.

## Dados escolares e dashboard da rede

- Os dados operacionais de cada escola ficam no schema próprio daquela escola. O isolamento por schema dispensa repetir uma coluna `tenant` em todas as tabelas escolares, salvo necessidade funcional específica.
- O dashboard do `GESTOR` apresenta informações consolidadas dos tenants de sua rede. Deve usar uma projeção/read model de rede, ou uma camada de consulta controlada, sempre identificando a rede e limitando as origens aos tenants autorizados.
- O dashboard não deve depender de um único `TenantContext` para representar vários schemas. A estratégia de atualização e consistência da projeção consolidada deve ser definida na implementação.
- A aplicação expõe snapshots por rede armazenados em `cognitedu_master.network_dashboard_snapshot`; o `NetworkDashboardConsolidationService` percorre os schemas ativos da rede e atualiza esses snapshots (inicialização, cron e refresh manual).

## Ata de Presença

- Cada tenant guarda calendário letivo (`school_calendar_*`) e chamadas (`attendance_session`/`attendance_record`) no próprio schema.
- O professor (registro escolar, sem schema próprio) é ligado ao usuário pelo e-mail: `teacher.email` = claim `email` do JWT.
- As presenças alimentam o dashboard do gestor: alertas de evasão por faltas e engajamento docente. Detalhes e endpoints em `INSTRUCTIONS.md`.

## Componentes a criar ou ajustar

- Entidades JPA e repositórios para usuários, redes, escolas/tenants e seus vínculos, mapeados para o schema administrativo.
- Serviço de autenticação para verificar credenciais e emitir JWTs.
- Configuração do Spring Security para validação dos tokens e autorização dos endpoints por perfil e escopo.
- `TenantInterceptor`, `TenantContext` e configuração de persistência para aplicar o tenant somente em operações escolares e limpar o contexto ao final de cada requisição.
- Serviço e modelo de leitura/projeção para o dashboard consolidado do `GESTOR`.
- Migrações administrativas devem ser executadas com credencial de migração. Em produção, a credencial da aplicação não deve ser proprietária nem superusuária do schema `cognitedu_master`; grants devem limitar acesso ao necessário.
- O script `docker/postgres/init/02-master-schema.sql` cria as tabelas administrativas em uma instalação nova. Em bancos existentes, executar a migração antes de iniciar a aplicação. No startup, os schemas escolares ativos registrados no master são preparados a partir de seus identificadores validados.

Implementar de forma compatível com Spring Boot 4 e Java 25, seguindo os padrões existentes no projeto.
