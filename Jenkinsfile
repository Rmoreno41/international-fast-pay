pipeline {
    agent any

    // Revisa el repositorio cada 5 minutos y ejecuta el pipeline solo si hay
    // cambios en main. Jenkins corre en local y GitHub no puede enviarle webhooks.
    triggers {
        pollSCM('H/5 * * * *')
    }

    // Variables comunes a todos los stages
    environment {
        IMAGEN  = 'rmoreno41/international-fast-pay'
        VERSION = "${env.BUILD_NUMBER}"                 // versión única por ejecución
    }

    stages {
        // Descarga el código del repositorio y la rama que dispararon el pipeline
        stage('Clonar repositorio') {
            steps {
                checkout scm
            }
        }

        // Construye la imagen a partir del Dockerfile
        stage('Construir imagen Docker') {
            steps {
                sh 'docker build -t $IMAGEN:$VERSION -t $IMAGEN:latest .'
            }
        }

        // Publica la imagen en Docker Hub usando credenciales guardadas en Jenkins,
        // para no escribir la contraseña en el código
        stage('Publicar imagen') {
            steps {
                withCredentials([usernamePassword(credentialsId: 'dockerhub',
                                                  usernameVariable: 'DH_USER',
                                                  passwordVariable: 'DH_TOKEN')]) {
                    sh 'echo "$DH_TOKEN" | docker login -u "$DH_USER" --password-stdin'
                    sh 'docker push $IMAGEN:$VERSION'
                    sh 'docker push $IMAGEN:latest'
                }
            }
        }

        // Despliega la versión recién publicada en Kubernetes, usando la credencial
        // de mínimo privilegio (ServiceAccount jenkins-deployer)
        stage('Desplegar en Kubernetes') {
            steps {
                withCredentials([file(credentialsId: 'kubeconfig-ifp', variable: 'KUBECONFIG')]) {
                    sh '''
                        sed "s#image: rmoreno41/international-fast-pay:.*#image: $IMAGEN:$VERSION#" k8s/deployment.yaml \
                          | kubectl apply -f -
                        kubectl apply -f k8s/service.yaml
                        kubectl annotate deployment/international-fast-pay \
                          kubernetes.io/change-cause="Jenkins build $VERSION: imagen $IMAGEN:$VERSION" --overwrite
                    '''
                }
            }
        }

        // Espera a que el rolling update termine; si los pods nuevos no quedan
        // listos a tiempo, el pipeline falla en vez de reportar un éxito falso
        stage('Verificar despliegue') {
            steps {
                withCredentials([file(credentialsId: 'kubeconfig-ifp', variable: 'KUBECONFIG')]) {
                    sh 'kubectl rollout status deployment/international-fast-pay --timeout=180s'
                }
            }
        }
    }

    // Se ejecuta siempre al terminar, aunque algún stage falle:
    // cierra la sesión de Docker Hub para no dejar credenciales abiertas
    post {
        always {
            sh 'docker logout || true'
        }
    }
}
