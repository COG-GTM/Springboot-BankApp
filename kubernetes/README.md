# End-to-End Setup for Deploying Applications with ArgoCD and EKS

This README provides a complete step-by-step guide with all the commands required to set up ArgoCD on an AWS EKS cluster, deploy your applications, and configure GitOps.

---

## **1. Create an EKS Cluster**

### **Create the Cluster Without a Node Group**
```bash
eksctl create cluster --name=bankapp \
                    --region=ap-south-1 \
                    --version=1.31 \
                    --without-nodegroup
```

### **Associate IAM OIDC Provider**
```bash
eksctl utils associate-iam-oidc-provider \
  --region ap-south-1 \
  --cluster bankapp \
  --approve
```

### **Create a Node Group**
```bash
eksctl create nodegroup --cluster=bankapp \
                     --region=ap-south-1 \
                     --name=bankapp \
                     --node-type=t2.medium \
                     --nodes=2 \
                     --nodes-min=2 \
                     --nodes-max=2 \
                     --node-volume-size=29 \
                     --ssh-access \
                     --ssh-public-key=k8s-in-one-shot
```

### **Install the EBS CSI Driver and a Default StorageClass**
The nightly backup's `mysql-backup-pvc` asks the cluster's default StorageClass for its volume, so the cluster needs the EBS CSI driver and a default StorageClass. `reclaimPolicy: Retain` keeps the EBS volume, and the dumps on it, if the claim or namespace is deleted. Replace `<account-id>` with your AWS account ID:
```bash
eksctl create iamserviceaccount --cluster bankapp --region ap-south-1 \
  --namespace kube-system --name ebs-csi-controller-sa \
  --role-name AmazonEKS_EBS_CSI_DriverRole --role-only \
  --attach-policy-arn arn:aws:iam::aws:policy/service-role/AmazonEBSCSIDriverPolicy \
  --approve
eksctl create addon --cluster bankapp --region ap-south-1 --name aws-ebs-csi-driver \
  --service-account-role-arn arn:aws:iam::<account-id>:role/AmazonEKS_EBS_CSI_DriverRole
cat <<'EOF' | kubectl apply -f -
apiVersion: storage.k8s.io/v1
kind: StorageClass
metadata:
  name: gp3
  annotations:
    storageclass.kubernetes.io/is-default-class: "true"
provisioner: ebs.csi.aws.com
reclaimPolicy: Retain
volumeBindingMode: WaitForFirstConsumer
parameters:
  type: gp3
  encrypted: "true"
EOF
kubectl get storageclass   # gp3 must be the only class marked (default)
```
If another class (such as `gp2`) is also marked `(default)`, remove its mark with `kubectl annotate storageclass gp2 storageclass.kubernetes.io/is-default-class-`.

---

## **2. Deploy ArgoCD**

### **Create the ArgoCD Namespace**
```bash
kubectl create namespace argocd
```

### **Install ArgoCD Using Official Manifests**
```bash
kubectl apply -n argocd -f https://raw.githubusercontent.com/argoproj/argo-cd/stable/manifests/install.yaml
```

### **Verify ArgoCD Pods**
```bash
watch kubectl get pods -n argocd
```

### **Install ArgoCD CLI**
```bash
curl --silent --location -o /usr/local/bin/argocd https://github.com/argoproj/argo-cd/releases/download/v2.4.7/argocd-linux-amd64
chmod +x /usr/local/bin/argocd
argocd version
```

### **Change ArgoCD Server Service Type to NodePort**
```bash
kubectl patch svc argocd-server -n argocd -p '{"spec": {"type": "NodePort"}}'
```

### **Verify the NodePort Service**
```bash
kubectl get svc -n argocd
```

### **Expose the Port on Security Groups**
- In the AWS Console, update the security group for your EKS worker nodes to allow inbound traffic on the NodePort assigned to the `argocd-server` service.

### **Access the ArgoCD Web UI**
- Open your browser and navigate to:
  ```
  http://<public-ip-of-worker-node>:<NodePort>
  ```

---

## **3. Configure ArgoCD for EKS**

### **Login to ArgoCD Using CLI**
```bash
argocd login <public-ip-of-worker-node>:<NodePort> --username admin
```

### **Retrieve the Default Admin Password**
```bash
kubectl get secret argocd-initial-admin-secret -n argocd -o jsonpath="{.data.password}" | base64 -d
```

### **Check Available Clusters in ArgoCD**
```bash
argocd cluster list
```

### **Get the EKS Cluster Context**
```bash
kubectl config get-contexts
```

### **Add EKS Cluster to ArgoCD**
```bash
argocd cluster add <cluster-context-name> --name bankapp-eks-cluster
```
- Replace `<cluster-context-name>` with your EKS cluster context name (e.g., `Madhup@bankapp.us-west-1.eksctl.io`).

---

## **4. Deploy Applications Using ArgoCD**

### **Prepare Kubernetes Manifests in a Git Repository**
- Organize your manifests (e.g., `namespace.yaml`, `deployment.yaml`, `service.yaml`) in a Git repository.

### **Create an Application in ArgoCD**
```bash
argocd app create bankapp \
  --repo <your-git-repo-url> \
  --path <path-to-manifests> \
  --dest-server https://kubernetes.default.svc \
  --dest-namespace bankapp-namespace
```

### **Sync the Application**
```bash
argocd app sync bankapp
```

### **Monitor Application Status**
```bash
argocd app list
```

---

## **5. Deploy NGINX Ingress Controller**

### **Install NGINX Ingress Controller Using Helm**
```bash
helm repo add ingress-nginx https://kubernetes.github.io/ingress-nginx
helm repo update
helm install ingress-nginx ingress-nginx/ingress-nginx \
  --namespace ingress-nginx --create-namespace
```

### **Verify Installation**
Check if the NGINX Ingress Controller pods are running:
```bash
kubectl get pods -n ingress-nginx
```

### **Retrieve the Load Balancer IP**
Get the external IP assigned to the NGINX Ingress Controller:
```bash
kubectl get svc -n ingress-nginx
```

### **Update DNS**
Point your domain (`junoon.trainwithshubham.com`) to the external IP of the NGINX Load Balancer.

---

## **6. Enable HTTPS for the Application**

### **Install Cert-Manager**
```bash
kubectl apply -f https://github.com/cert-manager/cert-manager/releases/download/v1.13.1/cert-manager.yaml
```

### **Create Let's Encrypt ClusterIssuer**
Save the following as `letsencrypt-clusterissuer.yaml`:
```yaml
apiVersion: cert-manager.io/v1
kind: ClusterIssuer
metadata:
  name: letsencrypt-prod
spec:
  acme:
    server: https://acme-v02.api.letsencrypt.org/directory
    email: your-email@example.com
    privateKeySecretRef:
      name: letsencrypt-prod-key
    solvers:
    - http01:
        ingress:
          class: nginx
```
Apply the ClusterIssuer:
```bash
kubectl apply -f letsencrypt-clusterissuer.yaml
```

### **Update Ingress with TLS Configuration**
- Modify your Ingress to include TLS and reference the `letsencrypt-prod` ClusterIssuer.
- Apply the updated Ingress:
```bash
kubectl apply -f <your-ingress-file>
```

### **Verify Certificate Issuance**
```bash
kubectl get certificate -n bankapp-namespace
```

---

## **7. Verify Deployment**

### **Check Deployed Resources**
```bash
kubectl get all -n bankapp-namespace
```

### **Access the Application**
- Open your browser and navigate to:
  ```
  https://junoon.trainwithshubham.com
  ```

---

## **8. Add Autoscaling**

### **Install the Metrics Server**
```bash
kubectl apply -f https://github.com/kubernetes-sigs/metrics-server/releases/latest/download/components.yaml
```

### **Get the Top Nodes and Pods**
```bash
  kubectl top nodes
  kubectl top pods -n bankapp-namespace
```
### **Apply HPA**
```bash
  kubectl apply -f bankapp-hpa.yml
```
---


## **9. Restore from Backup**

`mysql-backup-cronjob.yaml` runs every night at 02:00 UTC and writes a gzipped `mysqldump` of the database named in `bankapp-config` (`MYSQL_DATABASE`) to the `mysql-backup-pvc` volume as `<database>-<UTC timestamp>.sql.gz`. Dumps older than 7 days are pruned. Credentials come from `mysql-secret`. The volume comes from the cluster's default StorageClass (step 1 sets one up on EKS), so the dumps survive losing a node.

### **Take a Backup Now**
```bash
kubectl -n bankapp-namespace create job mysql-backup-manual-$(date +%s) --from=cronjob/mysql-backup
kubectl -n bankapp-namespace get jobs -l app=mysql-backup
kubectl -n bankapp-namespace logs job/<job-name>   # prints "Backup written: /backup/<file>"
```

### **Restore a Dump**
1. Stop writes to the database, pause the nightly backup and wait until every backup Job has finished (a Job waiting to retry has no running pod but is not finished). Go to step 2 only after this prints `Ready to restore`; if it stops with an error, fix the cause and run it again. Until step 3, don't take manual backups or run `argocd app sync bankapp`: both bypass the pause and could write to or read the database mid-restore:
   ```bash
   unfinished_backups='{{range .items}}{{$done := false}}{{range .status.conditions}}{{if and (or (eq .type "Complete") (eq .type "Failed")) (eq .status "True")}}{{$done = true}}{{end}}{{end}}{{if not $done}}{{.metadata.name}} {{end}}{{end}}|'
   kubectl -n bankapp-namespace scale deploy/bankapp-deploy --replicas=0 &&
     kubectl -n bankapp-namespace wait --for=delete pod -l app=bankapp-deploy --timeout=120s &&
     kubectl -n bankapp-namespace patch cronjob mysql-backup -p '{"spec":{"suspend":true}}' &&
     until [ "$(kubectl -n bankapp-namespace get jobs -l app=mysql-backup -o go-template="$unfinished_backups")" = "|" ]; do sleep 10; done &&
     echo "Ready to restore"
   ```
2. Run the restore Job. It lists the available dumps and restores the dump of the database named in `bankapp-config` with the newest timestamp in its file name (the time the backup started); to restore a specific dump, replace `latest` with its file name. The first command removes a Job left by an earlier attempt, so the restore can be retried:
   ```bash
   kubectl -n bankapp-namespace delete job mysql-restore --ignore-not-found --cascade=foreground
   cat <<'EOF' | kubectl apply -f -
   apiVersion: batch/v1
   kind: Job
   metadata:
     name: mysql-restore
     namespace: bankapp-namespace
   spec:
     backoffLimit: 0
     template:
       spec:
         restartPolicy: Never
         securityContext:
           runAsNonRoot: true
           runAsUser: 10001
           runAsGroup: 10001
           fsGroup: 10001
         containers:
         - name: restore
           image: mysql:8.0@sha256:7dcddc01f13bab2f15cde676d44d01f61fc9f99fe7785e86196dfc07d358ae2b
           command: ["/bin/bash", "-c"]
           args:
           - |
             set -euo pipefail
             ls -l /backup
             f="${BACKUP_FILE}"
             ts_glob="[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]T[0-9][0-9][0-9][0-9][0-9][0-9]Z"
             if [ "$f" = latest ]; then f="$(ls -1 /backup/"${MYSQL_DATABASE}"-${ts_glob}.sql.gz | tail -n 1 | xargs basename)"; fi
             case "$f" in "${MYSQL_DATABASE}"-${ts_glob}.sql.gz) ;; *) echo "$f is not a dump of ${MYSQL_DATABASE}" >&2; exit 1 ;; esac
             gunzip -c "/backup/$f" | tail -n 1 | grep -q '^-- Dump completed' || { echo "$f is incomplete or corrupt" >&2; exit 1; }
             echo "Restoring $f"
             gunzip -c "/backup/$f" | MYSQL_PWD="$(cat /etc/mysql-secret/MYSQL_ROOT_PASSWORD)" \
               mysql --host=mysql-svc --user=root
           env:
           - name: BACKUP_FILE
             value: latest
           - name: MYSQL_DATABASE
             valueFrom:
               configMapKeyRef:
                 name: bankapp-config
                 key: MYSQL_DATABASE
           volumeMounts:
           - name: backup
             mountPath: /backup
             readOnly: true
           - name: mysql-secret
             mountPath: /etc/mysql-secret
             readOnly: true
         volumes:
         - name: backup
           persistentVolumeClaim:
             claimName: mysql-backup-pvc
         - name: mysql-secret
           secret:
             secretName: mysql-secret
   EOF
   kubectl -n bankapp-namespace wait --for=condition=complete job/mysql-restore --timeout=600s
   kubectl -n bankapp-namespace logs job/mysql-restore
   ```
3. Only after the wait above prints `condition met`, bring the application back, resume the nightly backup and clean up. If the Job failed or timed out, keep the application stopped, check the logs and retry step 2. If you are restoring after a bad release, first roll `bankapp-deploy` back to the last good image (revert the image tag in Git and let ArgoCD sync): the app runs with `spring.jpa.hibernate.ddl-auto=update`, so the bad release's image would recreate the tables it added:
   ```bash
   kubectl -n bankapp-namespace scale deploy/bankapp-deploy --replicas=2
   kubectl -n bankapp-namespace patch cronjob mysql-backup -p '{"spec":{"suspend":false}}'
   kubectl -n bankapp-namespace delete job mysql-restore
   ```

The dump is taken with `--databases --add-drop-database`, so restoring drops and recreates that database: tables added after the backup are removed too.
