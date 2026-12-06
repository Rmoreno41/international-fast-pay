# Documentación técnica: CI/CD con seguridad y monitoreo de International Fast Pay

Laboratorio técnico, Actividad 1 (segunda entrega del proyecto) – Fundamentos de DevOps.
Repositorio: https://github.com/Rmoreno41/international-fast-pay


## 1. Introducción

Esta entrega continúa el proyecto de la Actividad 3 ([documentación de la entrega anterior](documentacion-tecnica.md)). Sobre la misma API en Quarkus (Java 21) se agregaron tres capas:

- **Seguridad en el CI:** SonarCloud para análisis estático de código y Snyk para vulnerabilidades en dependencias, además de Gitleaks, que ya estaba.
- **Despliegue real:** el CD con Jenkins ahora despliega en Kubernetes y verifica que el despliegue termine bien.
- **Monitoreo:** Prometheus recolecta métricas del clúster y de la aplicación, y Grafana las muestra en un dashboard con una alerta.

SonarCloud también responde a la retroalimentación de la entrega anterior, que sugería sumar calidad estática.

## 2. Flujo CI/CD

```mermaid
flowchart LR
    A[Rama de trabajo] --> B[Pull request hacia main]
    B --> C[CI: GitHub Actions]
    C -->|Gitleaks, pruebas, SonarCloud y Snyk en verde| D[Merge a main]
    C -->|en rojo| A
    D --> E[CD: Jenkins]
    E --> F[Imagen versionada en Docker Hub]
    F --> G[Kubernetes: rolling update]
    G --> H[Prometheus]
    H --> I[Grafana: dashboard y alerta]
```

Un ejemplo real del flujo completo es la actualización de Quarkus:

1. Snyk encontró 46 vulnerabilidades en las dependencias en el PR #10 y el CI quedó en rojo.
2. Se actualizó Quarkus de 3.15.1 a 3.33.5 en la misma rama; el CI pasó y se hizo merge.
3. Jenkins construyó la imagen `:2`, la publicó y la desplegó en Kubernetes con un rolling update, sin cortar el servicio.

Cada despliegue de Jenkins queda anotado en el historial del Deployment con su número de build:

![Historial de despliegues](capturas/21-rollout-history-jenkins.png)

En el historial hay dos revisiones con "Jenkins build 4". La revisión 6 no fue un despliegue de Jenkins: es la versión inexistente `:999` de la simulación 1 (sección 6), aplicada a mano con `kubectl set image`. Ese comando no actualiza la anotación, así que la revisión heredó el texto del build anterior. La revisión 7 es el rollback: Kubernetes reactivó la revisión 5 y le asignó un número nuevo, por eso la 5 ya no aparece.

![Detalle de la revisión 6](capturas/21a-rollout-revision6-imagen-999.png)

Solo los cambios que pasan por el pipeline quedan registrados correctamente; un cambio manual deja un historial engañoso.

## 3. Herramientas y justificación

Se mantienen las herramientas de la entrega anterior (GitHub, GitHub Actions, Maven, Gitleaks, Jenkins, Docker y Docker Hub). Las nuevas son:

| Herramienta | Uso en el proyecto | Por qué se eligió |
|---|---|---|
| **SonarCloud** | Análisis estático (SAST) y Quality Gate en el CI | Es la versión en la nube de SonarQube, gratuita para repositorios públicos. El runner de GitHub Actions corre en internet y no puede llegar a un SonarQube levantado en el equipo local |
| **JaCoCo** | Cobertura de pruebas | SonarCloud no mide cobertura por sí mismo; lee el reporte que genera JaCoCo |
| **Snyk** | Análisis de dependencias (SCA) | El código propio es mínimo y la mayor parte de lo que corre son librerías de terceros. Snyk las compara contra una base de vulnerabilidades conocidas (CVE) |
| **Kubernetes** (Docker Desktop) | Despliegue de la aplicación | Viene incluido en Docker Desktop, sin costo. Mantiene el estado deseado, reemplaza pods caídos y despliega sin cortar el servicio |
| **Helm** | Instalación de Prometheus y Grafana | Gestor de paquetes de Kubernetes. La configuración queda en un archivo versionado (`values.yaml`) |
| **kube-prometheus-stack** | Prometheus, Grafana, Alertmanager, kube-state-metrics y node-exporter | Un solo chart con todo el stack de monitoreo, estándar en Kubernetes |
| **Micrometer** | Métricas de la aplicación en `/q/metrics` | Una dependencia de Quarkus publica métricas de peticiones HTTP, memoria y JVM en formato Prometheus |
| **Maven Wrapper** | Versión fija de Maven | Cualquier máquina usa la misma versión de Maven, sin instalarla |

### Decisiones de diseño

- **SonarCloud en vez de SonarQube en un contenedor:** restricción de red. El CI corre en servidores de GitHub y no ve el `localhost` del equipo.
- **Jenkins con permisos mínimos en el clúster:** en lugar de usar el kubeconfig de administrador, se creó una ServiceAccount (`jenkins-deployer`) que solo puede leer y actualizar el Deployment y el Service de International Fast Pay. El archivo de permisos (`k8s/rbac/`) lo aplica un administrador; Jenkins no puede cambiar sus propios permisos.
- **Imagen de Jenkins como código:** la imagen que se usaba en la entrega anterior solo existía en el equipo. Ahora está definida en `jenkins/Dockerfile` (Jenkins LTS, cliente de Docker y `kubectl` v1.36.1, la misma versión del clúster).
- **Dashboard propio:** en Docker Desktop, cAdvisor solo reporta el consumo a nivel de pod, sin las etiquetas de contenedor. Los dashboards genéricos del chart quedan vacíos, así que se construyó uno para International Fast Pay.

## 4. Integración de las herramientas en el pipeline

### CI: GitHub Actions

Archivo: `.github/workflows/ci.yml`

| Paso | Qué hace | Por qué en ese orden |
|---|---|---|
| Descarga del repositorio | `fetch-depth: 0` | Gitleaks revisa el historial y SonarCloud distingue el código nuevo del existente |
| Detectar secretos | Gitleaks | Al inicio, para fallar rápido. Fijado por SHA |
| Instalar Java y dependencias | Java 21 con caché de Maven | — |
| Compilar y ejecutar pruebas | `mvn -B verify` | Genera el código compilado y el reporte de JaCoCo que necesita SonarCloud |
| Análisis de calidad con SonarCloud | `sonar-maven-plugin:5.9.0.7382` con `-Dsonar.qualitygate.wait=true` | Después de las pruebas. Con `qualitygate.wait`, el paso falla si el Quality Gate no pasa, y la protección de `main` bloquea el merge |
| Instalar Snyk CLI | `snyk/actions/setup`, fijado por SHA | Snyk corre en el runner, con el mismo Java y Maven del build |
| Análisis de dependencias con Snyk | `snyk test --severity-threshold=high` | Falla con vulnerabilidades altas o críticas. Las medias y bajas se reportan sin bloquear |

Configuración de SonarCloud en el `pom.xml`: organización `rmoreno41`, proyecto `Rmoreno41_international-fast-pay` y la ruta del reporte de JaCoCo. Los tokens (`SONAR_TOKEN`, `SNYK_TOKEN`) están en los secretos de GitHub.

### CD: Jenkins

Archivo: `Jenkinsfile`

El pipeline se dispara solo: con `pollSCM('H/5 * * * *')`, Jenkins revisa el repositorio cada 5 minutos y ejecuta el pipeline cuando hay cambios en `main`. Se usa sondeo y no webhook porque Jenkins corre en local y GitHub no puede llegar a él.

| Stage | Qué hace |
|---|---|
| Clonar repositorio | `checkout scm` |
| Construir imagen Docker | `docker build` con el número de build como versión |
| Publicar imagen | Publica en Docker Hub con la credencial `dockerhub` |
| Desplegar en Kubernetes | Con la credencial `kubeconfig-ifp`: reemplaza la versión de la imagen en `k8s/deployment.yaml` con `sed` y la aplica con `kubectl apply`; aplica `k8s/service.yaml`; anota el `change-cause` con el número de build |
| Verificar despliegue | `kubectl rollout status --timeout=180s`: si los pods nuevos no pasan la readinessProbe en 3 minutos, el pipeline falla |

`kubectl apply` responde apenas Kubernetes acepta el cambio, no cuando los pods están funcionando. El stage de verificación evita que Jenkins reporte un éxito con la aplicación caída.

![Stages del build en Jenkins](capturas/20-jenkins-stages-cd-kubernetes.png)

El build #5 incluyó tres commits, con su autor y hora, lo que da trazabilidad del commit al despliegue:

![Commits incluidos en el build #5](capturas/20a-jenkins-build5-cambios-incluidos.png)

El registro de sondeo muestra que Jenkins consulta el repositorio cada 5 minutos; cuando la última revisión de `main` ya fue construida, no ejecuta nada:

![Registro de sondeo de Jenkins](capturas/20b-jenkins-polling-scm.png)

### Kubernetes

| Archivo | Contenido |
|---|---|
| `k8s/deployment.yaml` | 2 réplicas; requests de 100m de CPU y 128Mi de memoria; límites de 500m y 256Mi; readinessProbe y livenessProbe sobre `/estado` |
| `k8s/service.yaml` | Service NodePort (30080) con el puerto nombrado `http` |
| `k8s/rbac/jenkins-deployer.yaml` | ServiceAccount, Role, RoleBinding y token de Jenkins |

![Pods en Running](capturas/16-k8s-deployment-pods-running.png)

![International Fast Pay respondiendo desde Kubernetes](capturas/18-k8s-service-navegador-estado.png)

Al borrar un pod a mano, el Deployment crea otro de inmediato para mantener las 2 réplicas:

![Autorrecuperación](capturas/17-k8s-pod-recreado.png)
*[Captura pendiente]*

### Monitoreo

1. La aplicación publica sus métricas en `/q/metrics` (Micrometer):

![Métricas de la aplicación](capturas/22-metricas-q-metrics-local.png)

2. Un `ServiceMonitor` (`k8s/monitoring/servicemonitor-ifp.yaml`) le indica a Prometheus que visite `/q/metrics` en cada pod cada 15 segundos. Prometheus recolecta los dos pods:

![Targets de Prometheus](capturas/23-prometheus-targets-international-fast-pay.png)

3. Prometheus y Grafana se instalaron con Helm (chart `kube-prometheus-stack` 94.5.0) usando `k8s/monitoring/values.yaml`, que incluye un ajuste para Docker Desktop: sin él, node-exporter no arranca.

## 5. Evidencia de seguridad

El detalle está en el [informe de seguridad](seguridad/informe-seguridad.md). En resumen:

| Herramienta | Hallazgo | Resultado |
|---|---|---|
| SonarCloud | Action de Gitleaks referenciada por una etiqueta que se puede mover (riesgo de cadena de suministro) | Quality Gate fallido en el PR #9; corregido fijando el SHA |
| Snyk | 46 vulnerabilidades (4 críticas, 42 altas) en dependencias de Quarkus 3.15.1 | Corregido con Quarkus 3.33.5; 0 altas y críticas |
| RBAC | Jenkins con permisos mínimos en el clúster | Comprobado con `kubectl auth can-i` |

![Quality Gate fallido](capturas/14-sonarcloud-quality-gate-fallido.png)

![Quality Gate aprobado](capturas/15-sonarcloud-quality-gate-aprobado.png)

## 6. Evidencia de monitoreo

### Dashboard

Dashboard "International Fast Pay" (`k8s/monitoring/dashboard-international-fast-pay.json`), en http://localhost:30300/d/international-fast-pay:

![Dashboard de International Fast Pay](capturas/24-grafana-dashboard-international-fast-pay.png)

| Panel | Pregunta que responde | Fuente |
|---|---|---|
| Pods listos | ¿El servicio está arriba? Verde con 2, naranja con 1, rojo con 0 | kube-state-metrics |
| Reinicios | ¿Algún pod se está cayendo? | kube-state-metrics |
| Latencia promedio | ¿Qué tan rápido responde la API? | Micrometer |
| CPU por pod | ¿Cuánto procesador usa? | cAdvisor |
| Memoria por pod | ¿Cuánta memoria usa frente al límite de 256 MiB? | cAdvisor y kube-state-metrics |
| Peticiones por segundo | ¿Cuánto tráfico recibe, por endpoint y código de respuesta? | Micrometer |

Valores observados: cada pod usa entre 83 y 86 MiB de los 256 MiB del límite; la latencia promedio de `/estado` está entre 1.1 y 1.7 ms. Sin usuarios hay un tráfico de base de 0.3 peticiones por segundo, que son las propias sondas de Kubernetes: readiness cada 10 s (0.1) más liveness cada 20 s (0.05), por 2 pods.

### Alerta

| Campo | Valor |
|---|---|
| Nombre | International Fast Pay - pods no disponibles |
| Condición | Menos de 2 pods listos |
| Evaluación | Cada 10 segundos |
| Periodo de espera | 30 segundos (evita alertas por cambios breves, como un rolling update normal) |
| Severidad | `critical` |

![Alerta en estado Normal](capturas/25-grafana-alerta-normal.png)

### Simulación de incidentes

**Simulación 1: despliegue de una versión que no existe.** A las 18:21:37 se cambió la imagen a `:999`. El pod nuevo quedó en `ImagePullBackOff`, pero los dos pods anteriores siguieron atendiendo: el rolling update no elimina pods viejos hasta que el nuevo está listo. "Pods listos" se mantuvo en 2 y la alerta no se disparó. A las 18:25:33 se recuperó con `kubectl rollout undo`.

![Servicio protegido durante el despliegue roto](capturas/26-simulacion1-despliegue-roto-servicio-protegido.png)

![ImagePullBackOff](capturas/27-simulacion1-imagepullbackoff.png)

![Rollback](capturas/28-simulacion1-rollback.png)

**Simulación 2: caída total.** Se escaló el Deployment a 0 réplicas, simulando un error de operación.

| Hora | Evento |
|---|---|
| 18:26:53 | `kubectl scale --replicas=0` |
| 18:27:00 | Alerta en Pending |
| 18:27:30 | Alerta en Firing (detección) |
| 18:29:06 | `kubectl scale --replicas=2` (inicio de la recuperación) |
| 18:29:30 | 2 pods listos y alerta en Normal |

- Tiempo de detección (MTTD): 37 segundos.
- Tiempo de recuperación (MTTR): 2 minutos 37 segundos, de los cuales 1 minuto 36 segundos fue la respuesta humana y 24 segundos la recuperación técnica.

![Alerta disparada](capturas/29-simulacion2-alerta-firing.png)

![Recuperación](capturas/30-simulacion2-recuperacion-alerta-normal.png)

![Historial de la alerta](capturas/31-simulacion2-historial-alerta.png)

## 7. Reflexión sobre eficiencia operativa

Parto de mi experiencia personal. Trabajo en una empresa con sistemas legados que incorporó DevOps hace apenas dos años, por la necesidad de desplegar más rápido. Después de este curso quedo preocupado: al entender la cultura DevOps a profundidad, veo que en mi empresa no se implementó DevOps, solo se adoptaron herramientas. Eso es lo más valioso que me deja el curso: las herramientas por sí solas no bastan; su valor aparece cuando se integran con la cultura.

El taller lo demuestra en la práctica. Una implementación correcta evita errores humanos que pueden ser muy costosos. Hoy un commit en main llega solo hasta Kubernetes, pasando por cinco controles, sin que nadie ejecute un comando. En cambio, cada paso manual genera sobrecostos, y lo viví en el propio taller: la corrección de las vulnerabilidades estuvo lista en el código a las 10:58, pero llegó a producción a las 4:38, porque todavía no existía el despliegue automático. Además, el único registro engañoso en el historial de despliegues lo dejó un cambio hecho a mano.

Entre las herramientas, considero que Snyk es fundamental. Con la llegada de la IA se están encontrando vulnerabilidades en librerías que llevaban años funcionando, posiblemente de forma insegura, y herramientas como esta, con su base de datos actualizada, nos permiten reaccionar a tiempo. En este proyecto mi código tenía pocas líneas y, aun así, la aplicación heredaba 46 vulnerabilidades de sus dependencias.

Por último, la observabilidad con Prometheus y Grafana conecta directamente con la segunda vía de DevOps: la retroalimentación. Monitorear permite mantener la calidad del sistema y actuar sobre los incidentes, pero sobre todo aprender de ellos. La caída real que tuvimos se detectó 13 minutos después y por casualidad; con la alerta configurada, una caída similar en la simulación se detectó en 37 segundos. Ahora lo que más tiempo toma es la respuesta humana, y ese es el siguiente punto a mejorar.

Esto me hizo pensar en una idea de SRE: los accidentes son normales, y casi siempre vienen de una protección que falta más que de un error de alguien. En nuestra caída no hubo un culpable, hubo una sonda con la configuración por defecto y ninguna alerta. Por eso me parece más realista invertir en detectar y recuperar rápido que pretender que nunca va a fallar nada.

## 8. Mejoras propuestas

- Conectar la alerta a un canal del equipo y escribir un runbook con los pasos de diagnóstico y recuperación.
- GitOps (Argo CD o Flux): que el pipeline actualice la versión en Git y el clúster se sincronice desde el repositorio.
- Sondas con `smallrye-health` (`/q/health/ready` y `/q/health/live`) en lugar de `/estado`.
- Revisar el límite de CPU con pruebas de carga: en la caída real los pods llegaron a 0.45 de 0.5 núcleos.
- Desactivar en Prometheus los componentes del plano de control que Docker Desktop no expone, para evitar alertas falsas.
