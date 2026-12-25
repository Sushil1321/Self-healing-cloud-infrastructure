# AWS EC2 deployment

This setup runs the backend and MySQL on one EC2 instance. MySQL data is kept in a Docker volume. The backend container gets access to the Docker socket so it can build and recover application containers.

The CloudFormation template limits the dashboard and deployed app ports to the `AdminCidr` you provide. `AdminEmail` limits who can use the GitHub deployment feature. Use the email from the account you registered in the dashboard.

Before creating a stack:

1. Run the GitHub Actions workflow successfully so Docker Hub has `sushil1321/self-healing-backend:latest`.
2. In the AWS console, select a region and check that the `t3.micro` instance type is eligible for the account's Free plan/credits.
3. Find your current public IP and enter it as a `/32` CIDR, for example `203.0.113.10/32`.
4. Create a CloudFormation stack from `stack.yaml`, with `AdminEmail` and `AdminCidr` set.

The stack uses an EC2 instance, an 8 GB EBS root volume, a public IPv4 address, and a VPC. Check the AWS Free Tier and credit balance before creating it. Stop or delete the stack when you are done testing.

After the instance finishes its first boot, open the dashboard URL shown in the stack outputs and sign in with your existing dashboard account. The app deployment ports 8082–8099 are reachable only from the `AdminCidr`.

To update the backend after a new CI image is pushed, connect with Systems Manager Session Manager and run:

```bash
sudo bash /opt/self-healing-infrastructure/deploy/aws/start.sh
```
